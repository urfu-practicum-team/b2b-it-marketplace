package ru.urfu.marketplace.files.access.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.files.access.entity.StoredFile;
import ru.urfu.marketplace.files.access.repository.StoredFileRepository;
import ru.urfu.marketplace.files.storage.FileStorage;

import java.io.IOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FileService {
    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private final StoredFileRepository files;
    private final FileStorage storage;
    private final List<FileAccessPolicy> accessPolicies;

    public FileService(StoredFileRepository files, FileStorage storage,
                       List<FileAccessPolicy> accessPolicies) {
        this.files = files;
        this.storage = storage;
        this.accessPolicies = accessPolicies;
    }

    @Transactional
    public FileMeta upload(UUID owner, MultipartFile upload, String purpose) throws IOException {
        if (upload.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String name = upload.getOriginalFilename();
        name = name == null ? "" : name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.isBlank() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String type = upload.getContentType();
        if (type == null || type.length() > 127) {
            type = MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
        UUID id = UUID.randomUUID();
        String key = switch (purpose) {
            case "PORTFOLIO" -> "works/" + id;
            case "DISPUTE" -> "disputes/" + id;
            case "DELIVERABLE" -> "deliverables/" + id;
            case "PASSPORT", "INN_DOC" -> {
                validateDocument(upload, name.toLowerCase(Locale.ROOT), type);
                yield "verification/" + id;
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        try (var input = new DigestInputStream(upload.getInputStream(), digest)) {
            long size = storage.write(key, input);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            storage.delete(key);
                        } catch (IOException error) {
                            log.error("Could not remove rolled-back upload {}", id, error);
                        }
                    }
                }
            });
            return files.save(new StoredFile(id, owner, key, name, type, size, HexFormat.of().formatHex(digest.digest()), purpose)).metadata();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось сохранить файл.", error);
        }
    }

    private static void validateDocument(MultipartFile upload, String name, String type) throws IOException {
        String signature;
        try (var input = upload.getInputStream()) {
            signature = HexFormat.of().formatHex(input.readNBytes(8));
        }
        boolean valid = switch (type) {
            case "application/pdf" -> name.endsWith(".pdf") && signature.startsWith("255044462d");
            case "image/png" -> name.endsWith(".png") && signature.equals("89504e470d0a1a0a");
            case "image/jpeg" -> (name.endsWith(".jpg") || name.endsWith(".jpeg")) && signature.startsWith("ffd8ff");
            default -> false;
        };
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Загрузите документ в формате PDF, JPEG или PNG.");
        }
    }

    @Transactional(readOnly = true)
    public FileMeta requireDocument(UUID owner, UUID id, String purpose) {
        var file = files.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        var meta = file.metadata();
        if (!owner.equals(file.ownerId()) || !purpose.equals(meta.purpose())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return meta;
    }

    /** Метаданные документов из уже отобранных по правам доступа заявок. */
    @Transactional(readOnly = true)
    public Map<UUID, FileMeta> documents(Collection<UUID> ids) {
        return files.findAllById(ids).stream().map(StoredFile::metadata)
                .filter(meta -> "PASSPORT".equals(meta.purpose()) || "INN_DOC".equals(meta.purpose()))
                .collect(Collectors.toMap(FileMeta::id, meta -> meta));
    }

    @Transactional(readOnly = true)
    public FileDownload download(UUID requester, boolean admin, UUID id) {
        var file = files.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var meta = file.metadata();
        var context = new FileAccessContext(id, file.ownerId(), meta.purpose(), file.portfolioItemId(),
                file.submissionId(), file.disputeId(), admin);
        if (accessPolicies.stream().noneMatch(policy -> policy.canRead(requester, context))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var content = storage.read(file.storageKey()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new FileDownload(meta.originalName(), content);
    }

    public List<FileMeta> replaceAttachments(UUID owner, UUID itemId, List<UUID> ids) {
        var requested = new HashSet<>(ids);
        var locked = files.lockAttachments(itemId, requested);
        var selected = locked.stream().filter(f -> requested.contains(f.id())).toList();
        if (selected.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        for (var file : selected) {
            if (!file.isPortfolio() || !owner.equals(file.ownerId())
                    || file.portfolioItemId() != null && !itemId.equals(file.portfolioItemId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        }
        locked.forEach(f -> f.attach(requested.contains(f.id()) ? itemId : null));
        return selected.stream().map(StoredFile::metadata).toList();
    }

    /** Прикрепляет загруженные исполнителем файлы результата к сдаче. Вызывать внутри транзакции. */
    public List<FileMeta> attachDeliverables(UUID owner, UUID submissionId, List<UUID> ids) {
        var byId = lockOwnedFiles(owner, ids, "DELIVERABLE");
        for (var file : byId.values()) {
            if (file.submissionId() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Файл уже прикреплён к другой сдаче.");
            }
            file.attachToSubmission(submissionId);
        }
        return ids.stream().map(id -> byId.get(id).metadata()).toList();
    }

    public List<FileMeta> attachEvidence(UUID owner, UUID disputeId, List<UUID> ids) {
        var byId = lockOwnedFiles(owner, ids, "DISPUTE");
        for (var file : byId.values()) {
            if (file.disputeId() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Файл уже прикреплён к спору.");
            }
            file.attachToDispute(disputeId);
        }
        return ids.stream().map(id -> byId.get(id).metadata()).toList();
    }

    private Map<UUID, StoredFile> lockOwnedFiles(UUID owner, List<UUID> ids, String purpose) {
        var requested = new HashSet<>(ids);
        if (requested.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Файлы не должны повторяться.");
        }
        var byId = files.lockByIds(requested).stream().collect(Collectors.toMap(StoredFile::id, f -> f));
        if (byId.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Файл не найден.");
        }
        for (var file : byId.values()) {
            if (!purpose.equals(file.metadata().purpose()) || !owner.equals(file.ownerId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        }
        return byId;
    }

    public Map<UUID, List<FileMeta>> evidence(Collection<UUID> disputes) {
        return files.findByDisputeIdInOrderByCreatedAtAscIdAsc(disputes).stream()
                .collect(Collectors.groupingBy(StoredFile::disputeId, Collectors.mapping(StoredFile::metadata, Collectors.toList())));
    }

    public Map<UUID, List<FileMeta>> deliverables(Collection<UUID> submissions) {
        return files.findBySubmissionIdInAndPurposeOrderByCreatedAtAscIdAsc(submissions, "DELIVERABLE").stream()
                .collect(Collectors.groupingBy(StoredFile::submissionId, Collectors.mapping(StoredFile::metadata, Collectors.toList())));
    }

    public Map<UUID, List<FileMeta>> attachments(Collection<UUID> items) {
        return files.findByPortfolioItemIdInAndPurposeOrderByCreatedAtAscIdAsc(items, "PORTFOLIO").stream()
                .collect(Collectors.groupingBy(StoredFile::portfolioItemId, Collectors.mapping(StoredFile::metadata, Collectors.toList())));
    }
}

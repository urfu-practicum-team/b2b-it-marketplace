package ru.urfu.marketplace.users.profiles.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.urfu.marketplace.files.access.service.FileService;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemInput;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse;
import ru.urfu.marketplace.users.profiles.entity.PortfolioItem;
import ru.urfu.marketplace.users.profiles.repository.ExecutorProfileRepository;
import ru.urfu.marketplace.users.profiles.repository.PortfolioItemRepository;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PortfolioService {
    private final PortfolioItemRepository items;
    private final ExecutorProfileRepository executors;
    private final FileService files;

    public PortfolioService(PortfolioItemRepository items, ExecutorProfileRepository executors, FileService files) {
        this.items = items;
        this.executors = executors;
        this.files = files;
    }

    public List<PortfolioItemResponse> list(UUID executor) {
        var works = items.findByExecutorIdOrderByCreatedAtDescIdDesc(executor);
        if (works.isEmpty()) {
            return List.of();
        }
        var attachments = files.attachments(works.stream().map(PortfolioItem::id).toList());
        return works.stream().map(item -> item.response(attachments.getOrDefault(item.id(), List.of()))).toList();
    }

    private void requireProjectOrFile(PortfolioItemInput input) {
        if (input.projectUrl() == null && (input.fileIds() == null || input.fileIds().isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите ссылку на проект или прикрепите файл.");
        }
    }

    public List<PortfolioItemResponse> publicList(UUID executor) {
        if (!executors.existsById(executor)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return list(executor);
    }

    @Transactional
    public PortfolioItemResponse create(UUID owner, PortfolioItemInput input) {
        requireProjectOrFile(input);
        var item = items.save(new PortfolioItem(owner, input));
        return item.response(files.replaceAttachments(owner, item.id(), input.fileIds() == null ? List.of() : input.fileIds()));
    }

    @Transactional
    public PortfolioItemResponse edit(UUID owner, UUID id, PortfolioItemInput input) {
        var item = items.findItemById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!owner.equals(item.executorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        requireProjectOrFile(input);
        item.update(input);
        return item.response(files.replaceAttachments(owner, id, input.fileIds() == null ? List.of() : input.fileIds()));
    }
}

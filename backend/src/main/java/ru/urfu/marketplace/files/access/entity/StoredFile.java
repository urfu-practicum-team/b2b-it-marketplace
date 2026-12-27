package ru.urfu.marketplace.files.access.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import ru.urfu.marketplace.files.access.dto.FileMeta;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "files")
public class StoredFile {
    @Id private UUID id;
    private UUID ownerId;
    private UUID portfolioItemId;
    private UUID submissionId;
    private UUID disputeId;
    private String storageKey;
    private String originalName;
    private String contentType;
    private long sizeBytes;
    private String sha256;
    private String purpose;
    private Instant createdAt;

    protected StoredFile() {}

    public StoredFile(UUID id, UUID ownerId, String storageKey, String originalName, String contentType, long sizeBytes, String sha256) {
        this(id, ownerId, storageKey, originalName, contentType, sizeBytes, sha256, "PORTFOLIO");
    }

    public StoredFile(UUID id, UUID ownerId, String storageKey, String originalName, String contentType, long sizeBytes,
                      String sha256, String purpose) {
        this.id = id;
        this.ownerId = ownerId;
        this.storageKey = storageKey;
        this.originalName = originalName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.purpose = purpose;
        createdAt = Instant.now();
    }

    public FileMeta metadata() { return new FileMeta(id, originalName, contentType, sizeBytes, purpose, createdAt); }
    public UUID id() { return id; }
    public UUID ownerId() { return ownerId; }
    public UUID portfolioItemId() { return portfolioItemId; }
    public UUID submissionId() { return submissionId; }
    public boolean isPortfolio() { return "PORTFOLIO".equals(purpose); }
    public UUID disputeId() { return disputeId; }
    public void attachToDispute(UUID id) { disputeId = id; }
    public String storageKey() { return storageKey; }
    public void attach(UUID itemId) { portfolioItemId = itemId; }
    public void attachToSubmission(UUID id) { submissionId = id; }
}

package ru.urfu.marketplace.users.profiles.entity;

import jakarta.persistence.*;
import ru.urfu.marketplace.files.access.dto.FileMeta;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemInput;
import ru.urfu.marketplace.users.profiles.dto.PortfolioItemResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "portfolio_items")
public class PortfolioItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    private UUID executorId;
    private String title;
    private String description;
    private String projectUrl;
    private Short completedYear;
    private Instant createdAt;
    private Instant updatedAt;

    protected PortfolioItem() {}

    public PortfolioItem(UUID executorId, PortfolioItemInput input) {
        this.executorId = executorId;
        createdAt = Instant.now();
        update(input);
    }

    public void update(PortfolioItemInput input) {
        title = input.title().strip();
        description = input.description();
        projectUrl = input.projectUrl();
        completedYear = input.completedYear();
        updatedAt = Instant.now();
    }

    public UUID id() { return id; }
    public UUID executorId() { return executorId; }

    public PortfolioItemResponse response(List<FileMeta> files) {
        return new PortfolioItemResponse(id, title, description, projectUrl, completedYear, files, createdAt);
    }
}

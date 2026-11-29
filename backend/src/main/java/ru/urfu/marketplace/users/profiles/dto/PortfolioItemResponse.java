package ru.urfu.marketplace.users.profiles.dto;

import ru.urfu.marketplace.files.access.dto.FileMeta;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PortfolioItemResponse(UUID id, String title, String description, String projectUrl, Short completedYear,
                                    List<FileMeta> files, Instant createdAt) {}

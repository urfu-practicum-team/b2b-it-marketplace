package ru.urfu.marketplace.users.profiles.dto;

import jakarta.validation.constraints.*;
import org.hibernate.validator.constraints.URL;

import java.util.List;
import java.util.UUID;

public record PortfolioItemInput(@NotBlank @Size(max = 200) String title, String description,
                                 @URL @Pattern(regexp = "(?i)https?://[^\\s/?#]+(?:[/?#].*)?") @Size(max = 500) String projectUrl,
                                 @Min(1990) @Max(2100) Short completedYear,
                                 List<@NotNull UUID> fileIds) {}

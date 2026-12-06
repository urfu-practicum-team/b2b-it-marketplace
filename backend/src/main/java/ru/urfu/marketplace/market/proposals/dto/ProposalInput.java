package ru.urfu.marketplace.market.proposals.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ProposalInput(@NotBlank @Size(min = 20) String coverLetter,
                            @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal price,
                            @NotNull @Positive @Max(32767) @Digits(integer = 5, fraction = 0) BigDecimal durationDays) {
    public ProposalInput {
        if (coverLetter != null) {
            coverLetter = coverLetter.strip();
        }
    }
}

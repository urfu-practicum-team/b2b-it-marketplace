package ru.urfu.marketplace.users.verification.checks;

import org.springframework.stereotype.Component;
import ru.urfu.marketplace.users.verification.dto.VerificationChecks;
import ru.urfu.marketplace.users.verification.dto.VerificationResponse;

@Component
public record VerificationReview(PassportVerification passport, InnVerification inn, PortfolioVerification portfolio) {
    public VerificationChecks evaluate(VerificationResponse request, VerificationChecks reported) {
        return new VerificationChecks(passport.verify(request, reported.passport()),
                inn.verify(request, reported.inn()), portfolio.verify(request, reported.portfolio()));
    }
}

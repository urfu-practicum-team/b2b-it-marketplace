package ru.urfu.marketplace.users.verification.checks;

import ru.urfu.marketplace.users.verification.dto.VerificationResponse;

@FunctionalInterface
public interface PortfolioVerification {
    CheckResult verify(VerificationResponse request, CheckResult manualResult);
}

package ru.urfu.marketplace.users.verification.checks;

import ru.urfu.marketplace.users.verification.dto.VerificationResponse;

@FunctionalInterface
public interface PassportVerification {
    CheckResult verify(VerificationResponse request, CheckResult manualResult);
}

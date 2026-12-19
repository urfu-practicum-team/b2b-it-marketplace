package ru.urfu.marketplace.users.verification.dto;

import ru.urfu.marketplace.users.verification.checks.CheckResult;

import static ru.urfu.marketplace.users.verification.checks.CheckResult.PASSED;
import static ru.urfu.marketplace.users.verification.checks.CheckResult.PENDING;

public record VerificationChecks(CheckResult passport, CheckResult inn, CheckResult portfolio) {
    public boolean complete() {
        return passport != null && inn != null && portfolio != null
                && passport != PENDING && inn != PENDING && portfolio != PENDING;
    }

    public boolean allPassed() {
        return passport == PASSED && inn == PASSED && portfolio == PASSED;
    }
}

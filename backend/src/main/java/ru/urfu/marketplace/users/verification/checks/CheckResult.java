package ru.urfu.marketplace.users.verification.checks;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum CheckResult {
    PENDING, PASSED, FAILED;

    @JsonCreator
    static CheckResult fromJson(String value) {
        return valueOf(value);
    }
}

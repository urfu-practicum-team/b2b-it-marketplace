package ru.urfu.marketplace.users.identity.dto;

import ru.urfu.marketplace.users.identity.entity.UserAccount;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserResponse(UUID id, String email, String fullName, String phone, String role, String status,
                           boolean emailConfirmed, OffsetDateTime createdAt) {

    public static UserResponse from(UserAccount account) {
        return new UserResponse(account.getId(), account.getEmail(), account.getFullName(), account.getPhone(),
                account.getRole().name(), account.getStatus().name(), account.isEmailConfirmed(), account.getCreatedAt());
    }
}

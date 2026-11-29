package ru.urfu.marketplace.users.identity.service;

import ru.urfu.marketplace.users.identity.entity.UserRole;

import java.util.UUID;

public record CurrentUser(UUID id, UserRole role) {
}

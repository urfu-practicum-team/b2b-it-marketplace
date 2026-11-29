package ru.urfu.marketplace.users.identity.service;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.users.identity.entity.UserStatus;
import ru.urfu.marketplace.users.identity.repository.AuthSessionRepository;
import ru.urfu.marketplace.users.identity.repository.UserRepository;

import java.util.UUID;

/**
 * Через этот сервис меняются хеш пароля и статус учётной записи. Смена пароля,
 * блокировка и мягкое удаление отзывают все refresh-сессии в той же транзакции.
 * Прямой UPDATE таблицы users обходит отзыв. Разблокировка требует нового входа.
 */
@Service
@Transactional
public class AccountSecurityService {

    private final UserRepository users;
    private final AuthSessionRepository sessions;

    AccountSecurityService(UserRepository users, AuthSessionRepository sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    public void replacePasswordHash(UUID userId, String encodedPassword) {
        if (users.updatePasswordHash(userId, encodedPassword) > 0) {
            sessions.revokeAll(userId);
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    public void changeStatus(UUID userId, UserStatus status) {
        if (users.updateStatus(userId, status) > 0 && status != UserStatus.ACTIVE) {
            sessions.revokeAll(userId);
        }
    }
}

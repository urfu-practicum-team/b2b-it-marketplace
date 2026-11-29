package ru.urfu.marketplace.users.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_sessions")
public class AuthSession {

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID refreshTokenId;

    @Column(nullable = false)
    private Instant expiresAt;

    protected AuthSession() {}

    public AuthSession(UUID id, UUID userId, UUID refreshTokenId, Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.refreshTokenId = refreshTokenId;
        this.expiresAt = expiresAt;
    }
}

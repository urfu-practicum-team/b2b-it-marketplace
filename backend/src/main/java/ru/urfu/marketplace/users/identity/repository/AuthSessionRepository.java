package ru.urfu.marketplace.users.identity.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.urfu.marketplace.users.identity.entity.AuthSession;

import java.time.Instant;
import java.util.UUID;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {

    @Modifying
    @Query("""
            update AuthSession session set session.refreshTokenId = :replacement
            where session.id = :sessionId and session.userId = :userId
                and session.refreshTokenId = :currentToken and session.expiresAt > CURRENT_TIMESTAMP
            """)
    int rotate(UUID sessionId, UUID userId, UUID currentToken, UUID replacement);

    @Modifying
    @Query("delete from AuthSession session where session.id = :sessionId and session.userId = :userId")
    void revoke(UUID sessionId, UUID userId);

    @Modifying
    @Query("delete from AuthSession session where session.userId = :userId")
    void revokeAll(UUID userId);

    @Modifying
    @Query("delete from AuthSession session where session.userId = :userId and session.expiresAt <= :now")
    void deleteExpired(UUID userId, Instant now);
}

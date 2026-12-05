package ru.urfu.marketplace.users.identity.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.urfu.marketplace.users.identity.dto.TokenPair;
import ru.urfu.marketplace.users.identity.dto.AuthResponse;
import ru.urfu.marketplace.users.identity.dto.UserResponse;
import ru.urfu.marketplace.users.identity.entity.AuthSession;
import ru.urfu.marketplace.users.identity.entity.UserAccount;
import ru.urfu.marketplace.users.identity.entity.UserStatus;
import ru.urfu.marketplace.users.identity.repository.AuthSessionRepository;
import ru.urfu.marketplace.users.identity.repository.UserRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthSessions {

    private static final Duration SESSION_TTL = Duration.ofDays(7);

    private final AuthSessionRepository sessions;
    private final UserRepository users;
    private final AuthTokens tokens;

    AuthSessions(AuthSessionRepository sessions, UserRepository users, AuthTokens tokens) {
        this.sessions = sessions;
        this.users = users;
        this.tokens = tokens;
    }

    @Transactional
    public TokenPair open(UserAccount account) {
        var now = now();
        var sessionId = UUID.randomUUID();
        var tokenId = UUID.randomUUID();
        var expiresAt = now.plus(SESSION_TTL);
        sessions.deleteExpired(account.getId(), now);
        sessions.save(new AuthSession(sessionId, account.getId(), tokenId, expiresAt));
        return tokens.issue(account, sessionId, tokenId, now, expiresAt);
    }

    @Transactional
    public Optional<AuthResponse> refresh(String refreshToken) {
        return tokens.readRefresh(refreshToken).flatMap(refresh -> {
            var account = users.findById(refresh.userId())
                    .filter(user -> user.getStatus() == UserStatus.ACTIVE);

            if (account.isEmpty()) {
                return Optional.empty();
            }
            var replacement = UUID.randomUUID();
            if (sessions.rotate(refresh.sessionId(), refresh.userId(), refresh.tokenId(), replacement) == 0) {
                return Optional.empty();
            }
            var pair = tokens.issue(account.get(), refresh.sessionId(), replacement, now(), refresh.expiresAt());
            return Optional.of(new AuthResponse(pair, UserResponse.from(account.get())));
        });
    }

    @Transactional
    public void logout(String refreshToken) {
        tokens.readRefresh(refreshToken).ifPresent(refresh -> sessions.revoke(refresh.sessionId(), refresh.userId()));
    }

    private Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }
}

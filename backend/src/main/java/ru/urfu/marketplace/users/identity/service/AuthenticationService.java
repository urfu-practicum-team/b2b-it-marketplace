package ru.urfu.marketplace.users.identity.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import ru.urfu.marketplace.users.identity.dto.AuthResponse;
import ru.urfu.marketplace.users.identity.dto.TokenPair;
import ru.urfu.marketplace.users.identity.dto.UserResponse;
import ru.urfu.marketplace.users.identity.entity.UserAccount;
import ru.urfu.marketplace.users.identity.entity.UserStatus;
import ru.urfu.marketplace.users.identity.repository.UserRepository;

import java.util.Optional;
import java.util.UUID;

@Service
public class AuthenticationService {

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthTokens tokens;

    /**
     * Хеш для проверки пароля при неизвестном email. Благодаря этой проверке
     * по времени ответа сложнее отличить неизвестный email от неверного пароля.
     */
    private final String dummyPasswordHash;

    AuthenticationService(UserRepository users, PasswordEncoder passwords, AuthTokens tokens) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
    }

    public Optional<AuthResponse> login(String email, String password) {
        if (email == null || email.isBlank() || email.length() > 255 || password == null || password.length() > 72) {
            return Optional.empty();
        }

        var account = users.findByEmail(email.strip()).orElse(null);
        String hash = account == null ? dummyPasswordHash : account.getPasswordHash();
        if (!passwords.matches(password, hash) || account == null || account.getStatus() == UserStatus.DELETED) {
            return Optional.empty();
        }
        if (account.getStatus() == UserStatus.BLOCKED) {
            throw new BlockedAccount();
        }
        return Optional.of(new AuthResponse(issueTokens(account), UserResponse.from(account)));
    }

    public Optional<TokenPair> refresh(String refreshToken) {
        return tokens.refreshSubject(refreshToken)
                .flatMap(users::findById)
                .filter(account -> account.getStatus() == UserStatus.ACTIVE)
                .map(this::issueTokens);
    }

    private TokenPair issueTokens(UserAccount account) {
        return tokens.issue(account.getId(), account.getRole().name());
    }
}

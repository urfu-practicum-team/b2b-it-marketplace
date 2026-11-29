package ru.urfu.marketplace.users.identity.service;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;
import ru.urfu.marketplace.users.identity.dto.TokenPair;
import ru.urfu.marketplace.users.identity.entity.UserAccount;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class AuthTokens {

    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);
    private static final JwsHeader HEADER = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    AuthTokens(JwtEncoder encoder, JwtDecoder decoder) {
        this.encoder = encoder;
        this.decoder = decoder;
    }

    Optional<RefreshClaims> readRefresh(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            var jwt = decoder.decode(token);
            if ("refresh".equals(jwt.getClaims().get("token_use"))
                    && jwt.getExpiresAt() != null && jwt.getExpiresAt().isAfter(Instant.now())
                    && jwt.getSubject() != null && jwt.getId() != null
                    && jwt.getClaims().get("sid") instanceof String sessionId) {
                return Optional.of(new RefreshClaims(UUID.fromString(jwt.getSubject()), UUID.fromString(sessionId),
                        UUID.fromString(jwt.getId()), jwt.getExpiresAt()));
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    TokenPair issue(UserAccount account, UUID sessionId, UUID refreshTokenId, Instant now, Instant refreshExpiresAt) {
        var access = claims(account.getId(), UUID.randomUUID(), now, now.plus(ACCESS_TTL), "access")
                .claim("role", account.getRole().name()).build();
        var refresh = claims(account.getId(), refreshTokenId, now, refreshExpiresAt, "refresh")
                .claim("sid", sessionId.toString()).build();

        return new TokenPair(sign(access), sign(refresh), ACCESS_TTL.toSeconds());
    }

    private JwtClaimsSet.Builder claims(UUID userId, UUID tokenId, Instant now, Instant expiresAt, String type) {
        return JwtClaimsSet.builder()
                .subject(userId.toString())
                .id(tokenId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("token_use", type);
    }

    private String sign(JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(HEADER, claims)).getTokenValue();
    }
}

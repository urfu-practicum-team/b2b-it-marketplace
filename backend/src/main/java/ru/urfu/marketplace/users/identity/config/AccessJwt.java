package ru.urfu.marketplace.users.identity.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import ru.urfu.marketplace.users.identity.entity.UserRole;
import ru.urfu.marketplace.users.identity.service.CurrentUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class AccessJwt implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Instant now = Instant.now();
        if (!"access".equals(jwt.getClaims().get("token_use"))
                || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
                || (jwt.getNotBefore() != null && jwt.getNotBefore().isAfter(now))) {
            throw new BadCredentialsException("Invalid access token");
        }

        try {
            UUID userId = parseId(jwt.getClaims().get("sub"));
            parseId(jwt.getClaims().get("jti"));
            if (!(jwt.getClaims().get("role") instanceof String roleName)) {
                throw new IllegalArgumentException("Missing role");
            }
            UserRole role = UserRole.valueOf(roleName);
            var principal = new CurrentUser(userId, role);
            return UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Invalid access token claims", exception);
        }
    }

    private UUID parseId(Object claim) {
        if (!(claim instanceof String value)) {
            throw new IllegalArgumentException("Missing ID");
        }
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid ID");
        }
        return id;
    }
}

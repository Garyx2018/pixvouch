package com.pixvouch.security;

import com.pixvouch.config.JwtProperties;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = "pixvouch-unit-test-jwt-secret-key-at-least-32-bytes";

    @Test
    void generateAndValidateToken_roundTripSucceeds() {
        JwtService jwtService = new JwtService(new JwtProperties(TEST_SECRET, 3600000L));
        User user = new User("Aarav Mehta", "aarav@pixvouch.dev", "$2a$10$hash", Role.DEVELOPER);
        user.setId(15L);

        String token = jwtService.generateToken(user);

        assertThat(jwtService.extractEmail(token)).isEqualTo("aarav@pixvouch.dev");
        assertThat(jwtService.extractUserId(token)).isEqualTo(15L);
        assertThat(jwtService.extractRole(token)).isEqualTo("DEVELOPER");
        assertThat(jwtService.isTokenValid(token, UserPrincipal.from(user))).isTrue();
    }

    @Test
    void extractEmail_tamperedToken_throwsJwtException() {
        JwtService jwtService = new JwtService(new JwtProperties(TEST_SECRET, 3600000L));
        User user = new User("Aarav Mehta", "aarav@pixvouch.dev", "$2a$10$hash", Role.DEVELOPER);
        user.setId(15L);

        String token = jwtService.generateToken(user);
        String tampered = token.substring(0, token.length() - 4) + "XXXX";

        assertThatThrownBy(() -> jwtService.extractEmail(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void constructor_shortSecret_throwsIllegalStateException() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties("too-short", 3600000L)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 UTF-8 bytes");
    }
}

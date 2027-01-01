package com.example.pharmacy.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

public class JwtUtilTest {

    private final JwtUtil jwt = new JwtUtil();

    @Test
    public void tokenCarriesUsernameAndRole() {
        String token = jwt.generateToken("alice", "ADMIN");

        assertEquals("alice", jwt.extractUsername(token));
        assertEquals("ADMIN", jwt.extractClaim(token, c -> c.get("role", String.class)));
    }

    @Test
    public void tokenExpiresAfterEightHours() {
        String token = jwt.generateToken("alice", "USER");
        Date issued = jwt.extractClaim(token, Claims::getIssuedAt);
        Date expires = jwt.extractClaim(token, Claims::getExpiration);

        assertEquals(8 * 60 * 60 * 1000L, expires.getTime() - issued.getTime(), 1000);
    }

    @Test
    public void tokenIsValidOnlyForItsOwnUser() {
        String token = jwt.generateToken("alice", "USER");

        assertTrue(jwt.isTokenValid(token, "alice"));
        assertFalse(jwt.isTokenValid(token, "mallory"));
    }

    @Test
    public void tamperedTokenIsRejected() {
        String token = jwt.generateToken("alice", "USER");
        String[] parts = token.split("\\.");
        // payload of another token, original signature
        String forgedPayload = jwt.generateToken("admin", "ADMIN").split("\\.")[1];
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThrows(JwtException.class, () -> jwt.extractUsername(forged));
    }

    @Test
    public void garbageIsRejected() {
        assertThrows(Exception.class, () -> jwt.extractUsername("not-a-jwt"));
    }

    @org.junit.jupiter.api.Test
    public void tokenIsNotValidForAnotherUsername() {
        JwtUtil util = new JwtUtil();
        String token = util.generateToken("bob", "CUSTOMER");
        org.junit.jupiter.api.Assertions.assertTrue(util.isTokenValid(token, "bob"));
        org.junit.jupiter.api.Assertions.assertFalse(util.isTokenValid(token, "alice"));
    }
}

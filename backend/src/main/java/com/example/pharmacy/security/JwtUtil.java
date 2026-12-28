package com.example.pharmacy.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;
import java.security.Key;
import java.util.Date;
import java.util.Map;
import java.util.function.Function;

@Component
public class JwtUtil {
    private static final String SECRET = "bXktdmVyeS1sb25nLXN1cGVyLXNlY3JldC1rZXktdGhhdC1pczMyLWJ5dGVzLWxvbmc=";

    // Built once: decoding the key and building the parser (with its JSON
    // deserializer) on every call was most of the cost of a request (see benchmarking.md)
    private final Key signInKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET));
    private final JwtParser parser = Jwts.parserBuilder().setSigningKey(signInKey).build();

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public <T> T extractClaim(String token, Function<Claims, T> resolver) {
        return resolver.apply(parseClaims(token));
    }

    public String generateToken(String username, String role) {
        return Jwts.builder()
                .setClaims(Map.of("role", role))
                .setSubject(username)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 8)) // 8h
                .signWith(signInKey, SignatureAlgorithm.HS256)
                .compact();
    }

    public boolean isTokenValid(String token, String username) {
        // one signature check for both claims (it used to parse the token twice)
        final Claims claims = parseClaims(token);
        return claims.getSubject().equals(username) && !claims.getExpiration().before(new Date());
    }

    private Claims parseClaims(String token) {
        return parser.parseClaimsJws(token).getBody();
    }
}

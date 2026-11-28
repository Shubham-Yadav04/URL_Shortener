package com.example.Url_Shortener.Services;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import jakarta.annotation.PostConstruct;

import java.security.Key;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    @Value("${app.jwt.secret}")
    private  String secret;
    @Value("${app.visitor-cookie.jwt-secret}")
    private String visitorCookieSecret;

    @PostConstruct
    void validateVisitorCookieSecret() {
        if (visitorCookieSecret == null
                || visitorCookieSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32
                || visitorCookieSecret.equals(secret)) {
            throw new IllegalStateException(
                    "VISITOR_COOKIE_JWT_SECRET must contain at least 32 bytes and differ from JWT_SECRET");
        }
    }

    private Key generateSecretKey(){
        return Keys.hmacShaKeyFor(secret.getBytes());
    }

    private Key generateVisitorSecretKey() {
        return Keys.hmacShaKeyFor(visitorCookieSecret.getBytes());
    }
    public String generateToken(String email, long expireTime, String tokenType){
        return Jwts.builder()
                .setSubject(email)
                .setId(UUID.randomUUID().toString())
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis()+expireTime))
                .claim("token_type", tokenType)
                .signWith(generateSecretKey())
                .compact();
    }

    public String generateVisitorToken(String visitorId, long expireTimeSeconds) {
        return Jwts.builder()
                .setSubject(visitorId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + expireTimeSeconds * 1000L))
                .claim("token_type", "visitor")
                .signWith(generateVisitorSecretKey())
                .compact();
    }

    public String extractVisitorId(String token) {
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(generateVisitorSecretKey())
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            return "visitor".equals(claims.get("token_type", String.class))
                    ? claims.getSubject()
                    : null;
        } catch (JwtException | IllegalArgumentException invalidToken) {
            return null;
        }
    }

    public String extractTokenType(String token){
        return extractClaims(token).get("token_type", String.class);
    }

    public String  extractEmail(String token){
        return Jwts.parserBuilder()
                .setSigningKey(generateSecretKey())
                .build()
                .parseClaimsJws(token)
                .getBody()
                .getSubject();
    }
    public Claims extractClaims(String token){
        return Jwts.parserBuilder()
                .setSigningKey(generateSecretKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }
    private boolean isTokenExpired(String token){
        return  extractClaims(token).getExpiration().before(new Date());
    }

    public  boolean isValidToken(String token,String username){
        final String  tokenUsername= extractEmail(token);
        return tokenUsername.equals(username) && !isTokenExpired(token);
    }

    public boolean isValidToken(String token, String username, String tokenType){
        try {
            Claims claims = extractClaims(token);
            return username.equals(claims.getSubject())
                    && tokenType.equals(claims.get("token_type", String.class))
                    && claims.getExpiration().after(new Date());
        } catch (JwtException | IllegalArgumentException invalidToken) {
            return false;
        }
    }
}

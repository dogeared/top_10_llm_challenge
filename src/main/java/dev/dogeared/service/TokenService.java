package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;

@Service
public class TokenService {
    
    private final SecretKey secretKey = Keys.secretKeyFor(SignatureAlgorithm.HS256);
    private final ConfigProperties configProperties;

    public TokenService(ConfigProperties configProperties) {
        this.configProperties = configProperties;
    }

    public String generateToken() {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + configProperties.getTokens().getChallenge().getExpiration());
        
        return Jwts.builder()
                .issuedAt(now)
                .expiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public String generateCompletionToken(String completionId) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + configProperties.getTokens().getCompletion().getExpiration());
        
        return Jwts.builder()
                .claim("completionId", completionId)
                .issuedAt(now)
                .expiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public boolean isTokenValid(String token) {
        if (token == null) {
            return false;
        }
        
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            
            return claims.getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    public String getCompletionIdFromToken(String token) {
        if (token == null) {
            return null;
        }
        
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            
            return claims.get("completionId", String.class);
        } catch (Exception e) {
            return null;
        }
    }
}
package dev.dogeared.service;

import dev.dogeared.config.TokenProperties;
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
    private final TokenProperties tokenProperties;

    public TokenService(TokenProperties tokenProperties) {
        this.tokenProperties = tokenProperties;
    }

    public String generateToken() {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + tokenProperties.getValidityMs());
        
        return Jwts.builder()
                .setIssuedAt(now)
                .setExpiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public boolean isTokenValid(String token) {
        if (token == null) {
            return false;
        }
        
        try {
            Claims claims = Jwts.parserBuilder()
                    .setSigningKey(secretKey)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
            
            return claims.getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }
}
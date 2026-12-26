package com.krikbuzz.live.security;
import com.krikbuzz.live.config.JwtProperties;
import com.krikbuzz.live.user.AppUser;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {
    private final SecretKey key; private final long expirationMillis;
    public JwtService(JwtProperties properties) {
        byte[] bytes=properties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        this.key=Keys.hmacShaKeyFor(bytes);
        if(properties.getExpirationMinutes()<1) throw new IllegalStateException("JWT_EXPIRATION_MINUTES must be positive");
        this.expirationMillis=properties.getExpirationMinutes()*60_000L;
    }
    public String createToken(AppUser user) {
        Instant now=Instant.now();
        return Jwts.builder().subject(user.getEmail()).claim("role", user.getRole().name())
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusMillis(expirationMillis))).signWith(key).compact();
    }
    public Claims parse(String token) { return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload(); }
}

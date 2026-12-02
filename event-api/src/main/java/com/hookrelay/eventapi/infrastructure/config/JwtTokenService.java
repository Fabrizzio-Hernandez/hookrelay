package com.hookrelay.eventapi.infrastructure.config;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class JwtTokenService {

    private final JwtEncoder jwtEncoder;
    private final HookRelayProperties properties;
    private final Clock clock;

    public JwtTokenService(JwtEncoder jwtEncoder, HookRelayProperties properties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    public TokenResult generateToken(String username) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plusSeconds(properties.security().jwtExpirationSeconds());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("hookrelay-event-api")
                .issuedAt(now)
                .expiresAt(expiresAt)
                .subject(username)
                .claim("roles", List.of("ADMIN"))
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new TokenResult(token, "Bearer", properties.security().jwtExpirationSeconds(), expiresAt);
    }

    public record TokenResult(String accessToken, String tokenType, long expiresIn, Instant expiresAt) {
    }
}

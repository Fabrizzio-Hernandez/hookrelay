package com.hookrelay.eventapi.infrastructure.adapter.in.web;

import com.hookrelay.eventapi.infrastructure.config.HookRelayProperties;
import com.hookrelay.eventapi.infrastructure.config.JwtTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "JWT token issuance for the web dashboard")
public class AuthController {

    private final HookRelayProperties properties;
    private final JwtTokenService jwtTokenService;

    public AuthController(HookRelayProperties properties, JwtTokenService jwtTokenService) {
        this.properties = properties;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate dashboard operator and issue a Bearer JWT")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        boolean userMatch = constantTimeEquals(properties.security().adminUsername(), request.username());
        boolean passMatch = constantTimeEquals(properties.security().adminPassword(), request.password());

        if (!userMatch || !passMatch) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.UNAUTHORIZED, "Invalid username or password");
            problem.setTitle("Authentication Failed");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
        }

        JwtTokenService.TokenResult token = jwtTokenService.generateToken(request.username());
        return ResponseEntity.ok(new LoginResponse(
                token.accessToken(),
                token.tokenType(),
                token.expiresIn(),
                token.expiresAt()
        ));
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    public record LoginRequest(
            @NotBlank String username,
            @NotBlank String password
    ) {
    }

    public record LoginResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            Instant expiresAt
    ) {
    }
}

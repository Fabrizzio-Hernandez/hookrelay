package com.hookrelay.eventapi.domain.service;

import java.security.SecureRandom;
import java.util.HexFormat;

public class SecretGenerator {

    private static final String PREFIX = "whsec_";
    private static final int SECRET_BYTES = 32;
    private final SecureRandom secureRandom = new SecureRandom();

    public String generate() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return PREFIX + HexFormat.of().formatHex(bytes);
    }
}

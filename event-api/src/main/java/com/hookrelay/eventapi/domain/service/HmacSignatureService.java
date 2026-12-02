package com.hookrelay.eventapi.domain.service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

public class HmacSignatureService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String VERSION_PREFIX = "v1=";

    public String sign(String secret, long timestampEpochSeconds, String rawPayload) {
        String signedContent = timestampEpochSeconds + "." + rawPayload;
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] digest = mac.doFinal(signedContent.getBytes(StandardCharsets.UTF_8));
            return VERSION_PREFIX + HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    public boolean verify(
            String secret,
            long timestampEpochSeconds,
            String rawPayload,
            String providedSignature,
            long nowEpochSeconds,
            long toleranceSeconds
    ) {
        if (secret == null || providedSignature == null || !providedSignature.startsWith(VERSION_PREFIX)) {
            return false;
        }
        if (Math.abs(nowEpochSeconds - timestampEpochSeconds) > toleranceSeconds) {
            return false;
        }
        String expected = sign(secret, timestampEpochSeconds, rawPayload);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSignature.getBytes(StandardCharsets.UTF_8)
        );
    }
}

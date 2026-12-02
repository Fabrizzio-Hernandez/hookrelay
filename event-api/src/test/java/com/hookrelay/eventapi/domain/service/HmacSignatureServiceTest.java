package com.hookrelay.eventapi.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignatureServiceTest {

    private final HmacSignatureService service = new HmacSignatureService();

    @Test
    void signsPayloadDeterministicallyWithV1Prefix() {
        String sig1 = service.sign("whsec_test_secret", 1700000000L, "{\"orderId\":42}");
        String sig2 = service.sign("whsec_test_secret", 1700000000L, "{\"orderId\":42}");

        assertThat(sig1).startsWith("v1=");
        assertThat(sig1).hasSize(3 + 64); // "v1=" + 64 hex chars (256-bit)
        assertThat(sig1).isEqualTo(sig2);
    }

    @Test
    void verifiesValidSignatureWithinReplayWindow() {
        long ts = 1700000000L;
        String payload = "{\"amount\":99}";
        String signature = service.sign("whsec_test_secret", ts, payload);

        boolean valid = service.verify("whsec_test_secret", ts, payload, signature, ts + 60, 300);

        assertThat(valid).isTrue();
    }

    @Test
    void rejectsTamperedPayloadOrWrongSecret() {
        long ts = 1700000000L;
        String signature = service.sign("whsec_test_secret", ts, "{\"amount\":99}");

        assertThat(service.verify("whsec_test_secret", ts, "{\"amount\":100}", signature, ts, 300)).isFalse();
        assertThat(service.verify("whsec_other", ts, "{\"amount\":99}", signature, ts, 300)).isFalse();
    }

    @Test
    void rejectsReplayOutsideToleranceWindow() {
        long ts = 1700000000L;
        String payload = "{\"amount\":99}";
        String signature = service.sign("whsec_test_secret", ts, payload);

        boolean valid = service.verify("whsec_test_secret", ts, payload, signature, ts + 301, 300);

        assertThat(valid).isFalse();
    }
}

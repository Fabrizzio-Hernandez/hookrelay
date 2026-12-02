package com.hookrelay.deliveryworker.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignerTest {

    private final HmacSigner signer = new HmacSigner();

    @Test
    void computesDeterministicV1HexSignature() {
        String sig1 = signer.sign("whsec_secret", 1700000000L, "{\"order\":123}");
        String sig2 = signer.sign("whsec_secret", 1700000000L, "{\"order\":123}");

        assertThat(sig1).startsWith("v1=").hasSize(67);
        assertThat(sig1).isEqualTo(sig2);
    }

    @Test
    void changesSignatureWhenTimestampOrPayloadChanges() {
        String base = signer.sign("whsec_secret", 1700000000L, "{\"order\":123}");
        String diffTs = signer.sign("whsec_secret", 1700000001L, "{\"order\":123}");
        String diffBody = signer.sign("whsec_secret", 1700000000L, "{\"order\":124}");

        assertThat(base).isNotEqualTo(diffTs);
        assertThat(base).isNotEqualTo(diffBody);
    }
}

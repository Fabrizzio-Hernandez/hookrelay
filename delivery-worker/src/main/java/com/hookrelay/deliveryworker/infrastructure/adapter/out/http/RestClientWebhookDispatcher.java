package com.hookrelay.deliveryworker.infrastructure.adapter.out.http;

import com.hookrelay.deliveryworker.application.port.out.WebhookHttpClientPort;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchRequest;
import com.hookrelay.deliveryworker.domain.model.HttpDispatchResult;
import com.hookrelay.deliveryworker.infrastructure.config.WorkerProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

@Component
public class RestClientWebhookDispatcher implements WebhookHttpClientPort {

    private final RestClient restClient;
    private final int maxSnippetChars;

    public RestClientWebhookDispatcher(RestClient webhookRestClient, WorkerProperties properties) {
        this.restClient = webhookRestClient;
        this.maxSnippetChars = Math.min(Math.max(properties.http().maxResponseSnippetChars(), 100), 1000);
    }

    @Override
    public HttpDispatchResult dispatch(HttpDispatchRequest request) {
        long startNanos = System.nanoTime();
        try {
            return restClient.post()
                    .uri(request.targetUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("User-Agent", "HookRelay-Worker/1.0")
                    .header("X-HookRelay-Delivery-Id", request.deliveryId().toString())
                    .header("X-HookRelay-Event-Id", request.eventId().toString())
                    .header("X-HookRelay-Timestamp", String.valueOf(request.timestampEpochSeconds()))
                    .header("X-HookRelay-Signature", request.signatureHeader())
                    .body(request.rawPayload())
                    .exchange((req, res) -> {
                        int statusCode = res.getStatusCode().value();
                        String snippet = readBoundedSnippet(res.getBody(), maxSnippetChars);
                        long elapsedMs = elapsedMillis(startNanos);
                        return HttpDispatchResult.httpResponse(statusCode, snippet, elapsedMs);
                    });
        } catch (Exception ex) {
            long elapsedMs = elapsedMillis(startNanos);
            String message = summarizeError(ex);
            if (isTimeout(ex)) {
                return HttpDispatchResult.timeout(message, elapsedMs);
            }
            return HttpDispatchResult.networkError(message, elapsedMs);
        }
    }

    static String readBoundedSnippet(InputStream body, int maxChars) throws IOException {
        if (body == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(Math.min(maxChars, 256));
        try (InputStreamReader reader = new InputStreamReader(body, StandardCharsets.UTF_8)) {
            char[] buf = new char[256];
            int remaining = maxChars;
            while (remaining > 0) {
                int read = reader.read(buf, 0, Math.min(buf.length, remaining));
                if (read == -1) {
                    break;
                }
                sb.append(buf, 0, read);
                remaining -= read;
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private static boolean isTimeout(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof HttpTimeoutException
                    || cursor instanceof HttpConnectTimeoutException
                    || cursor instanceof SocketTimeoutException
                    || cursor instanceof TimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static String summarizeError(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String msg = root.getMessage();
        String text = (msg != null && !msg.isBlank()) ? root.getClass().getSimpleName() + ": " + msg : root.getClass().getSimpleName();
        return text.length() <= 500 ? text : text.substring(0, 500);
    }

    private static long elapsedMillis(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}

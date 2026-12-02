package com.hookrelay.deliveryworker.domain.model;

public record HttpDispatchResult(
        Integer httpStatus,
        String responseBodySnippet,
        String errorMessage,
        long durationMs,
        boolean timedOut,
        boolean networkError
) {

    public static HttpDispatchResult httpResponse(int status, String bodySnippet, long durationMs) {
        return new HttpDispatchResult(status, bodySnippet, null, durationMs, false, false);
    }

    public static HttpDispatchResult timeout(String errorMessage, long durationMs) {
        return new HttpDispatchResult(null, null, errorMessage, durationMs, true, false);
    }

    public static HttpDispatchResult networkError(String errorMessage, long durationMs) {
        return new HttpDispatchResult(null, null, errorMessage, durationMs, false, true);
    }
}

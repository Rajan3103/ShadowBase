package com.shadowbase.service;

import java.net.http.HttpRequest;

/**
 * Signs the replayer's requests to the backend.
 * <p>
 * The backend only answers signed-in callers. The replayer is a program, so instead of logging
 * in it sends a shared secret in the {@code X-ShadowBase-Service-Key} header. The value comes
 * from the {@code SHADOWBASE_SERVICE_KEY} environment variable and must be the same as the
 * backend's {@code shadowbase.security.service-key}. Both default to the same local-development
 * value, so it works out of the box on one computer; set your own value anywhere shared.
 */
public final class BackendAuth {

    public static final String HEADER = "X-ShadowBase-Service-Key";
    static final String DEV_SERVICE_KEY = "shadowbase-local-dev-service-key";

    private static final String SERVICE_KEY = resolveKey();

    private BackendAuth() {
    }

    /** A new request builder that already carries the service key (use it for every backend call). */
    public static HttpRequest.Builder newRequest() {
        HttpRequest.Builder builder = HttpRequest.newBuilder();
        if (!SERVICE_KEY.isEmpty()) {
            builder.header(HEADER, SERVICE_KEY);
        }
        return builder;
    }

    private static String resolveKey() {
        String value = System.getenv("SHADOWBASE_SERVICE_KEY");
        return (value != null && !value.isBlank()) ? value.trim() : DEV_SERVICE_KEY;
    }
}

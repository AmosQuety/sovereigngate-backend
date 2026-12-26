package com.sovereigngate.shared.web;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.ext.Provider;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jboss.logging.MDC;

/** Gives every request an id that appears in the logs, the response header and error bodies. */
@Provider
@PreMatching
public class RequestIdFilter implements ContainerRequestFilter, ContainerResponseFilter {

    public static final String HEADER = "X-Request-Id";
    private static final String KEY = "requestId";
    // A caller's id is written to the logs, so only harmless characters are accepted
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    public static String current() {
        return (String) MDC.get(KEY);
    }

    @Override
    public void filter(ContainerRequestContext request) {
        String supplied = request.getHeaderString(HEADER);
        boolean usable = supplied != null && SAFE_ID.matcher(supplied).matches();
        MDC.put(KEY, usable ? supplied : "req_" + UUID.randomUUID());
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        if (current() != null) {
            response.getHeaders().putSingle(HEADER, current());
        }
    }
}

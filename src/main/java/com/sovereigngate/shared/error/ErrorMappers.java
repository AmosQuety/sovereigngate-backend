package com.sovereigngate.shared.error;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.sovereigngate.shared.web.RequestIdFilter;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.Map;
import java.util.TreeMap;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.jose4j.jwt.consumer.InvalidJwtException;

/** The one place where failures become HTTP responses, so every error has the same shape and leaks no internals. */
public class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    @ServerExceptionMapper
    Response expected(ApiException failure) {
        return respond(failure.code().status(), failure.code().name(), failure.getMessage(), Map.of());
    }

    @ServerExceptionMapper
    Response invalidInput(ConstraintViolationException failure) {
        Map<String, String> fields = new TreeMap<>();
        for (ConstraintViolation<?> violation : failure.getConstraintViolations()) {
            fields.put(lastSegment(violation.getPropertyPath()), violation.getMessage());
        }
        return respond(400, ErrorCode.VALIDATION_FAILED.name(), "Some fields are not valid", fields);
    }

    @ServerExceptionMapper
    Response unreadableBody(MismatchedInputException failure) {
        return respond(400, ErrorCode.VALIDATION_FAILED.name(), "The request body could not be read", Map.of());
    }

    @ServerExceptionMapper
    Response noToken(UnauthorizedException failure) {
        return unauthenticated(ErrorCode.AUTH_INVALID_TOKEN, "A valid access token is required");
    }

    /** Expiry has its own code, so a client knows to refresh its token instead of signing the user out. */
    @ServerExceptionMapper
    Response refusedToken(AuthenticationFailedException failure) {
        return isExpired(failure)
                ? unauthenticated(ErrorCode.AUTH_TOKEN_EXPIRED, "The access token has expired")
                : unauthenticated(ErrorCode.AUTH_INVALID_TOKEN, "A valid access token is required");
    }

    @ServerExceptionMapper
    Response forbidden(ForbiddenException failure) {
        return respond(403, ErrorCode.AUTH_FORBIDDEN.name(), "You are not allowed to do this", Map.of());
    }

    /** Failures raised by the framework itself, such as an unknown path or an unsupported method. */
    @ServerExceptionMapper
    Response framework(WebApplicationException failure) {
        int status = failure.getResponse().getStatus();
        if (status >= 500) {
            return unexpected(failure);
        }
        Response.Status known = Response.Status.fromStatusCode(status);
        String code = known == null ? "REQUEST_REJECTED" : known.name();
        String message = known == null ? "The request was rejected" : known.getReasonPhrase();
        return respond(status, code, message, Map.of());
    }

    @ServerExceptionMapper
    Response unexpected(Throwable failure) {
        LOG.error("Unhandled failure", failure);
        return respond(500, ErrorCode.INTERNAL_ERROR.name(), "An unexpected error occurred", Map.of());
    }

    private static Response unauthenticated(ErrorCode code, String message) {
        return Response.fromResponse(respond(code.status(), code.name(), message, Map.of()))
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .build();
    }

    private static boolean isExpired(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof InvalidJwtException invalid) {
                return invalid.hasExpired();
            }
        }
        return false;
    }

    private static Response respond(int status, String code, String message, Map<String, String> fields) {
        ErrorResponse body = ErrorResponse.of(code, message, RequestIdFilter.current(), fields);
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(body)
                .build();
    }

    private static String lastSegment(Path path) {
        String name = path.toString();
        for (Path.Node node : path) {
            name = node.getName() == null ? name : node.getName();
        }
        return name;
    }
}

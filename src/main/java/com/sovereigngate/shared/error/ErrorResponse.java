package com.sovereigngate.shared.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** The body of every error: {"error": {"code", "message", "requestId"}}. */
public record ErrorResponse(Detail error) {

    /** "fields" maps each invalid field to its problem. The catalogue spells requestId in camelCase. */
    public record Detail(
            String code,
            String message,
            @JsonProperty("requestId") String requestId,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, String> fields) {}

    static ErrorResponse of(String code, String message, String requestId, Map<String, String> fields) {
        return new ErrorResponse(new Detail(code, message, requestId, fields));
    }
}

package com.sovereigngate.shared.error;

/** An expected failure that the caller should see. The message is sent to the client, so it must hold nothing internal. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}

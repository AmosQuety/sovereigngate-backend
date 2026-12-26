package com.sovereigngate.providers;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum ProviderType {
    @JsonProperty("mtn")
    MTN,
    @JsonProperty("airtel")
    AIRTEL,
    @JsonProperty("flutterwave")
    FLUTTERWAVE,
    /** Moves no money. Exists only in development and tests: see {@link SandboxProvider}. */
    @JsonProperty("sandbox")
    SANDBOX
}

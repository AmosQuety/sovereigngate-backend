package com.sovereigngate.providers;

/** A provider's answer in our own terms, whatever the provider itself returned. */
public record ProviderResult(Outcome outcome, String providerReference) {

    public enum Outcome {
        PENDING,
        SUCCESS,
        FAILED
    }
}

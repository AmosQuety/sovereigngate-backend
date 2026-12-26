package com.sovereigngate.merchants;

import java.util.UUID;

/** Who is calling and for which merchant. Every merchant-owned query takes its merchant id from here. */
public record MerchantContext(UUID merchantId, String actorId) {}

package com.sovereigngate.payments;

import com.sovereigngate.providers.ProviderResult;
import com.sovereigngate.providers.ProviderType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** One attempt to collect money. The status is the latest state; payment_events keeps the full history. */
@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    private UUID id;

    private UUID merchantId;

    private UUID providerConnectionId;

    @Enumerated(EnumType.STRING)
    private ProviderType provider;

    private BigDecimal amount;

    private String currency;

    private String reference;

    private String providerReference;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    /** When the reconciliation job should next ask the provider. Null once the status is final. */
    private Instant nextVerifyAt;

    private int verifyAttempts;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    public Payment(UUID id, UUID merchantId, UUID providerConnectionId, NewPayment details, Instant firstCheckAt) {
        this.id = id;
        this.merchantId = merchantId;
        this.providerConnectionId = providerConnectionId;
        this.provider = details.provider();
        this.amount = details.amount();
        this.currency = details.currency();
        this.reference = details.reference();
        this.status = PaymentStatus.PENDING;
        this.nextVerifyAt = firstCheckAt;
    }

    boolean isPending() {
        return status == PaymentStatus.PENDING;
    }

    /** Applies the provider's answer. A payment that already has a final status never changes this way. */
    void recordProviderResult(ProviderResult result) {
        if (!isPending()) {
            throw new IllegalStateException("Payment " + id + " is already " + status);
        }
        // A later answer without a reference must not erase the one an earlier answer gave
        if (result.providerReference() != null) {
            providerReference = result.providerReference();
        }
        status = switch (result.outcome()) {
            case PENDING -> PaymentStatus.PENDING;
            case SUCCESS -> PaymentStatus.SUCCESS;
            case FAILED -> PaymentStatus.FAILED;
        };
        if (!isPending()) {
            nextVerifyAt = null;
        }
    }

    /** Counts a check by the reconciliation job that left the payment pending, and sets the next one. */
    void recordCheck(Instant nextCheckAt) {
        if (!isPending()) {
            throw new IllegalStateException("Payment " + id + " is already " + status);
        }
        verifyAttempts++;
        nextVerifyAt = nextCheckAt;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Payment payment && id.equals(payment.getId());
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}

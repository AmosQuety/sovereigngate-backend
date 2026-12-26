package com.sovereigngate.merchants;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A business that takes payments. Every other business record belongs to exactly one merchant. */
@Entity
@Table(name = "merchants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Merchant {

    @Id
    private UUID id;

    private String slug;

    @Enumerated(EnumType.STRING)
    private MerchantStatus status;

    @Override
    public boolean equals(Object other) {
        return other instanceof Merchant merchant && slug.equals(merchant.getSlug());
    }

    @Override
    public int hashCode() {
        return slug.hashCode();
    }
}

package com.sovereigngate.merchants;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Links an AuthHub user to a merchant with a role. */
@Entity
@Table(name = "merchant_users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantUser {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "merchant_id")
    private Merchant merchant;

    private String authhubUserId;

    @Enumerated(EnumType.STRING)
    private MerchantRole role;
}

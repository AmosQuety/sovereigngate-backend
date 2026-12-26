package com.sovereigngate.merchants;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class MerchantUserRepository implements PanacheRepositoryBase<MerchantUser, UUID> {

    List<MerchantUser> findMemberships(String authhubUserId) {
        return list("FROM MerchantUser m JOIN FETCH m.merchant WHERE m.authhubUserId = ?1", authhubUserId);
    }
}

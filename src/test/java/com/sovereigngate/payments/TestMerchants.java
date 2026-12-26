package com.sovereigngate.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.UUID;

/** Puts merchants straight into the database, because onboarding is not built yet. */
@ApplicationScoped
class TestMerchants {

    @Inject
    EntityManager entityManager;

    UUID create(String status) {
        UUID id = UUID.randomUUID();
        execute(
                "INSERT INTO merchants (id, name, slug, status, authhub_tenant_id, authhub_client_id) "
                        + "VALUES (?1, 'Test', ?2, ?3, ?2, ?2)",
                id,
                id.toString(),
                status);
        execute(
                "INSERT INTO provider_connections (id, merchant_id, provider, status) "
                        + "VALUES (?1, ?2, 'SANDBOX', 'CONNECTED')",
                UUID.randomUUID(),
                id);
        return id;
    }

    String addMember(UUID merchantId, String role) {
        String user = "user-" + UUID.randomUUID();
        addMember(merchantId, role, user);
        return user;
    }

    void addMember(UUID merchantId, String role, String user) {
        execute(
                "INSERT INTO merchant_users (id, merchant_id, authhub_user_id, role) VALUES (?1, ?2, ?3, ?4)",
                UUID.randomUUID(),
                merchantId,
                user,
                role);
    }

    long count(String table, UUID merchantId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> ((Number) entityManager
                                .createNativeQuery("SELECT count(*) FROM " + table + " WHERE merchant_id = ?1")
                                .setParameter(1, merchantId)
                                .getSingleResult())
                        .longValue());
    }

    void execute(String sql, Object... values) {
        QuarkusTransaction.requiringNew().run(() -> {
            var query = entityManager.createNativeQuery(sql);
            for (int i = 0; i < values.length; i++) {
                query.setParameter(i + 1, values[i]);
            }
            query.executeUpdate();
        });
    }
}

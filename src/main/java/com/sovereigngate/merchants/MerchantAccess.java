package com.sovereigngate.merchants;

import com.sovereigngate.shared.error.ApiException;
import com.sovereigngate.shared.error.ErrorCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jboss.logging.Logger;

/**
 * Decides which merchant a request acts for and whether the caller may do what they ask.
 *
 * <p>The design resolves the merchant from the token's client_id, but AuthHub access tokens do not carry client_id or
 * tenant_id yet. Until they do, the merchant comes from the user's membership, and a user with several memberships is
 * refused, because guessing could charge the wrong merchant. When AuthHub adds the claim, only this class changes.
 */
@ApplicationScoped
public class MerchantAccess {

    private static final Logger LOG = Logger.getLogger(MerchantAccess.class);

    @Inject
    MerchantUserRepository memberships;

    @Inject
    JsonWebToken token;

    @Transactional
    public MerchantContext require(Permission permission) {
        MerchantUser member = onlyMembership();
        requireActive(member.getMerchant());
        if (!member.getRole().allows(permission)) {
            LOG.warnf("Refused: role %s has no %s", member.getRole(), permission);
            throw new ApiException(ErrorCode.AUTH_FORBIDDEN, "Your role does not allow this");
        }
        return new MerchantContext(member.getMerchant().getId(), member.getAuthhubUserId());
    }

    private MerchantUser onlyMembership() {
        List<MerchantUser> found = memberships.findMemberships(token.getSubject());
        if (found.isEmpty()) {
            LOG.warn("Refused: the user belongs to no merchant");
            throw new ApiException(ErrorCode.AUTH_FORBIDDEN, "You do not belong to a merchant");
        }
        if (found.size() > 1) {
            LOG.warn("Refused: the user belongs to several merchants");
            throw new ApiException(
                    ErrorCode.MERCHANT_AMBIGUOUS, "You belong to several merchants, which is not supported yet");
        }
        return found.getFirst();
    }

    private static void requireActive(Merchant merchant) {
        switch (merchant.getStatus()) {
            case ACTIVE -> {}
            case SUSPENDED -> throw new ApiException(ErrorCode.MERCHANT_SUSPENDED, "This merchant is suspended");
            case ARCHIVED -> throw new ApiException(ErrorCode.MERCHANT_ARCHIVED, "This merchant is archived");
            case DRAFT -> throw new ApiException(ErrorCode.MERCHANT_NOT_ACTIVE, "This merchant is not active yet");
        }
    }
}

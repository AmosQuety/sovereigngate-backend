package com.sovereigngate.shared.security;

import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.jwt.JsonWebToken;

/**
 * Accepts only AuthHub access tokens that the user obtained themselves. AuthHub signs every kind of token with the same
 * key and issuer, so a valid signature alone is not enough:
 *
 * <ul>
 *   <li>refresh and pending-MFA tokens carry a "type" claim;
 *   <li>ID tokens, which may have been issued to another application, have no session id ("sid");
 *   <li>tokens of an administrator impersonating a user carry an "act" claim. They are refused because the
 *       administrator's actions would be recorded as the user's own.
 * </ul>
 */
@ApplicationScoped
public class AccessTokenGuard implements SecurityIdentityAugmentor {

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
        if (identity.getPrincipal() instanceof JsonWebToken token && !isUsersOwnAccessToken(token)) {
            return Uni.createFrom().failure(new AuthenticationFailedException("Not a user's own access token"));
        }
        return Uni.createFrom().item(identity);
    }

    private static boolean isUsersOwnAccessToken(JsonWebToken token) {
        return token.containsClaim("sid") && !token.containsClaim("type") && !token.containsClaim("act");
    }
}

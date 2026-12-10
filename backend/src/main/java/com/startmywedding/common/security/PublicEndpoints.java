package com.startmywedding.common.security;

/**
 * The one place for endpoints that don't need a login. Add new public paths here.
 * Everything not listed needs a valid token (see SecurityConfig for the role rules).
 */
public final class PublicEndpoints {

    private PublicEndpoints() {
    }

    // Public for every HTTP method.
    public static final String[] ANY_METHOD = {
            "/api/v1/health",
            "/actuator/health",
            // Spring forwards 404/500 here; without this a missing page would return 401.
            "/error",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/api/v1/rsvp/**"
    };

    // Public for GET only.
    // Careful: /vendors/** (plural) is the public vendor listing,
    // /vendor/** (singular) is the logged-in vendor's own area and needs ROLE_VENDOR.
    public static final String[] GET = {
            "/api/v1/vendors/**",
            "/api/v1/categories/**",
            "/api/v1/forum/**",
            "/api/v1/gallery/**",
            // Dev uploads (local storage only, 404 in prod).
            "/api/v1/dev-files/**"
    };

    // Public for POST only.
    public static final String[] POST = {
            "/api/v1/contact",
            // Auth: only these exact paths. Anything else under /api/v1/auth (e.g. /me) needs a token.
            // refresh and logout use the refresh cookie, not an access token.
            "/api/v1/auth/register/couple",
            "/api/v1/auth/register/vendor",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            // Password reset (SMW-50): the user isn't logged in, the token in the body is the proof
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            // Email verification by code (SMW-89): right after register, nobody is logged in yet,
            // and vendors can't log in before approval. The email in the body says who it's for.
            "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification",
            // Vendor application (SMW-96): vendors can't log in before approval,
            // the one-time token in X-Vendor-Application-Token is the proof
            "/api/v1/vendor-applications"
    };
}

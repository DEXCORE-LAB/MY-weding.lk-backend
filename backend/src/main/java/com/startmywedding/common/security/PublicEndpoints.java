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
            // TODO SMW-52: narrow this to the exact login/register/refresh paths.
            "/api/v1/auth/**",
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
            "/api/v1/contact"
    };
}

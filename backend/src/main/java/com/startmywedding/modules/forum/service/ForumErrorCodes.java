package com.startmywedding.modules.forum.service;

// Machine-readable ErrorResponse.code values and messages for forum moderation (SMW-140)
public final class ForumErrorCodes {

    // The author replies to or votes on their own hidden post, 409 (everyone else gets 404)
    public static final String FORUM_POST_HIDDEN = "FORUM_POST_HIDDEN";
    public static final String POST_HIDDEN_MESSAGE = "This post is hidden by an admin, so replies and votes are closed";

    // Another admin was first; their reason is kept, 409
    public static final String FORUM_POST_ALREADY_HIDDEN = "FORUM_POST_ALREADY_HIDDEN";
    public static final String POST_ALREADY_HIDDEN_MESSAGE = "This post is already hidden";

    private ForumErrorCodes() {
    }
}

package com.startmywedding.modules.gallery.service;

// Machine-readable ErrorResponse.code values and messages for the gallery (SMW-137)
public final class GalleryErrorCodes {

    // Posting and editing need a booking that isn't rejected or cancelled, 409
    public static final String GALLERY_BOOKING_REQUIRED = "GALLERY_BOOKING_REQUIRED";
    public static final String BOOKING_REQUIRED_MESSAGE = "You need at least one booking to share your wedding";

    // The post shows the wedding date and district, 409
    public static final String GALLERY_WEDDING_DETAILS_REQUIRED = "GALLERY_WEDDING_DETAILS_REQUIRED";
    public static final String WEDDING_DETAILS_REQUIRED_MESSAGE =
            "Add your wedding date and district before sharing your wedding";

    // Accounts made before SMW-94 have no bride and groom names, 409
    public static final String GALLERY_NAMES_REQUIRED = "GALLERY_NAMES_REQUIRED";
    public static final String NAMES_REQUIRED_MESSAGE = "Your account has no bride and groom names yet";

    // A photo id that isn't the couple's, was deleted, or is listed twice, 400
    public static final String GALLERY_PHOTO_INVALID = "GALLERY_PHOTO_INVALID";
    public static final String PHOTO_INVALID_MESSAGE = "One of the photos isn't available. Upload it again.";

    // Too many stored photos, 409
    public static final String GALLERY_PHOTO_LIMIT = "GALLERY_PHOTO_LIMIT";
    public static final String PHOTO_LIMIT_MESSAGE = "You have too many uploaded photos. Remove some and try again.";

    // The photo belongs to the public, waiting or rejected version, 409
    public static final String GALLERY_PHOTO_IN_USE = "GALLERY_PHOTO_IN_USE";
    public static final String PHOTO_IN_USE_MESSAGE = "This photo is part of your post. Edit the post to remove it.";

    // The submission was already approved or rejected, or another admin was first, 409
    public static final String GALLERY_ALREADY_REVIEWED = "GALLERY_ALREADY_REVIEWED";
    public static final String ALREADY_REVIEWED_MESSAGE = "This submission has already been reviewed";

    public static final String SUBMISSION_NOT_FOUND = "Submission not found. The couple may have changed their post.";
    public static final String PUBLIC_POST_NOT_FOUND = "Gallery post not found";
    public static final String PHOTO_NOT_FOUND = "Photo not found";
    public static final String POST_NOT_FOUND = "You don't have a gallery post";

    private GalleryErrorCodes() {
    }
}

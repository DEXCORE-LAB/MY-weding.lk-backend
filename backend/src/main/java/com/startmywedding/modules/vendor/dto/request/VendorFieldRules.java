package com.startmywedding.modules.vendor.dto.request;

/**
 * Field rules shared by the vendor application (SMW-96) and the business profile (SMW-121),
 * so both accept exactly the same phone numbers and links.
 */
public final class VendorFieldRules {

    // Same rule as the couple register phone, but required for vendors
    public static final String PHONE_REGEX = "^\\+?[0-9]{9,15}$";
    public static final String PHONE_MESSAGE = "must be 9 to 15 digits, optionally starting with +";

    // Optional link: blank means no link
    public static final String HTTPS_LINK_REGEX = "^(\\s*|https://\\S+)$";
    public static final String HTTPS_LINK_MESSAGE = "must be a link starting with https://";

    public static final int DESCRIPTION_MAX = 2000;

    private VendorFieldRules() {
    }
}

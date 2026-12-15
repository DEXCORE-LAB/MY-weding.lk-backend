package com.startmywedding.modules.vendor.service;

/**
 * Error codes and messages of the vendor packages API (SMW-109).
 */
public final class PackageErrorCodes {

    public static final String VENDOR_NOT_APPROVED = "VENDOR_NOT_APPROVED";
    public static final String PACKAGE_LIMIT_REACHED = "PACKAGE_LIMIT_REACHED";
    public static final String PACKAGE_EDIT_LIMIT_REACHED = "PACKAGE_EDIT_LIMIT_REACHED";
    public static final String PACKAGE_LOCKED = "PACKAGE_LOCKED";

    public static final String NOT_APPROVED_MESSAGE = "Your vendor account isn't approved";
    public static final String NOT_FOUND_MESSAGE = "Package not found";
    public static final String LIMIT_MESSAGE = "You have reached your limit of %d public packages";
    public static final String EDIT_LIMIT_MESSAGE = "This package was already edited %d times this month";
    public static final String LOCKED_MESSAGE = "This package has a confirmed booking and can't be changed";

    private PackageErrorCodes() {
    }
}

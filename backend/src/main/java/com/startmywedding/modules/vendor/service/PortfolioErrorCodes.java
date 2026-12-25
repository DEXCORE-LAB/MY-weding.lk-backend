package com.startmywedding.modules.vendor.service;

/**
 * Limits, error codes and messages of the vendor portfolio (SMW-122).
 */
public final class PortfolioErrorCodes {

    // LP, 25 Dec
    public static final int MAX_PHOTOS = 12;
    public static final int CAPTION_MAX = 100;

    public static final String PORTFOLIO_LIMIT_REACHED = "PORTFOLIO_LIMIT_REACHED";

    public static final String LIMIT_MESSAGE = "You can have up to " + MAX_PHOTOS + " portfolio photos. "
            + "Delete one to add another";
    public static final String NOT_FOUND_MESSAGE = "Photo not found";

    private PortfolioErrorCodes() {
    }
}

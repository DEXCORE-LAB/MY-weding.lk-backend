package com.startmywedding.modules.user.dto;

/**
 * Only a couple's two names, safe for public pages. Null for accounts made before SMW-94.
 */
public record CoupleNames(String brideName, String groomName) {
}

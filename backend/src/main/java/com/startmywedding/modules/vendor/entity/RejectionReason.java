package com.startmywedding.modules.vendor.entity;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Why an admin rejected an application (SMW-105). Saved as comma-separated codes in
 * vendor_application.rejection_reason, so never rename a code. The text goes into the rejection email.
 */
public enum RejectionReason {
    DOCUMENT_UNCLEAR("The PDF is hard to read. Please send a clear, complete copy."),
    DOCUMENT_INVALID("The PDF isn't a valid business document."),
    SOCIAL_LINK_NOT_BUSINESS("The social link doesn't show your business."),
    DETAILS_MISMATCH("Your business details don't match the proof you sent."),
    OTHER("Another reason, explained in the note below.");

    private final String emailText;

    RejectionReason(String emailText) {
        this.emailText = emailText;
    }

    public String emailText() {
        return emailText;
    }

    // Always in enum order, each code once
    public static String toColumn(Collection<RejectionReason> reasons) {
        return Arrays.stream(values()).filter(reasons::contains).map(Enum::name).collect(Collectors.joining(","));
    }

    // Unknown text (e.g. a row edited by hand) is skipped, so one bad row can't break the page
    public static List<RejectionReason> fromColumn(String codes) {
        if (codes == null || codes.isBlank()) {
            return List.of();
        }
        List<String> saved = Arrays.stream(codes.split(",")).map(String::trim).toList();
        return Arrays.stream(values()).filter(reason -> saved.contains(reason.name())).toList();
    }
}

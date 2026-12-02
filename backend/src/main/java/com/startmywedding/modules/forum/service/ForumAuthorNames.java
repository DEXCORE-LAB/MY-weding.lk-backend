package com.startmywedding.modules.forum.service;

import org.springframework.stereotype.Component;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// The name copied into a post or comment when it's written (LP: vendors show their business name)
@Component
public class ForumAuthorNames {

    private final VendorQueryService vendorQueryService;

    public ForumAuthorNames(VendorQueryService vendorQueryService) {
        this.vendorQueryService = vendorQueryService;
    }

    // fallback = a vendor without a business profile, so their user name was used instead
    public record AuthorName(String name, boolean fallback) {
    }

    // Couples: their user name. Vendors: the business name, or the user name if there's none. Never empty.
    public AuthorName resolve(UserAccount author) {
        if (author.role() != Role.VENDOR) {
            return new AuthorName(author.fullName(), false);
        }
        return vendorQueryService.findBusinessNameByUserId(author.id())
                .filter(name -> !name.isBlank())
                .map(name -> new AuthorName(name, false))
                .orElseGet(() -> new AuthorName(author.fullName(), true));
    }
}

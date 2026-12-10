package com.startmywedding.modules.vendor.service;

import java.time.Instant;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorApplicationRepository;
import com.startmywedding.modules.vendor.repository.VendorCategoryRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

/**
 * Saves a vendor application in ONE transaction (SMW-96): token use, account status, vendor row and
 * application row all commit together or not at all. Separate bean from the orchestrator, so the
 * @Transactional proxy really runs and the file upload stays outside the transaction.
 */
@Service
public class VendorApplicationWriter {

    private static final Logger log = LoggerFactory.getLogger(VendorApplicationWriter.class);

    private final VendorApplicantGateway gateway;
    private final UserService userService;
    private final VendorRepository vendorRepository;
    private final VendorCategoryRepository categoryRepository;
    private final VendorApplicationRepository applicationRepository;

    public VendorApplicationWriter(VendorApplicantGateway gateway, UserService userService,
            VendorRepository vendorRepository, VendorCategoryRepository categoryRepository,
            VendorApplicationRepository applicationRepository) {
        this.gateway = gateway;
        this.userService = userService;
        this.vendorRepository = vendorRepository;
        this.categoryRepository = categoryRepository;
        this.applicationRepository = applicationRepository;
    }

    @Transactional
    public VendorApplicationResponse write(String token, ApplicationSubmission submission, String proofKey) {
        // First: uses the token and moves the account; a later failure rolls this back too
        Long userId = gateway.submitApplication(token);
        VendorApplicationRequest data = submission.data();
        Instant now = Instant.now();

        String email = userService.findAccountById(userId).map(UserAccount::email)
                .orElseThrow(() -> new IllegalStateException("No account for vendor user " + userId));
        // Validated a moment ago; gone now means something is badly wrong, so roll back
        VendorCategory category = categoryRepository.findByCode(data.category())
                .filter(VendorCategory::isActive)
                .orElseThrow(() -> new IllegalStateException("Category disappeared: " + data.category()));

        Vendor vendor = vendorRepository.findByUserId(userId)
                .map(existing -> prepareReapply(existing, category, now))
                .orElseGet(() -> newVendor(userId, category));
        vendor.setBusinessName(data.businessName().trim());
        vendor.setPhone(data.phone().trim());
        vendor.setDistrict(District.valueOf(data.district()));
        vendor.setDescription(trimToNull(data.description()));
        vendor.setEmail(email);
        // Only this submission counts
        vendor.setVerifiedDocument(proofKey != null);
        vendor.setStatus(VendorStatus.PENDING);
        vendor = vendorRepository.save(vendor);

        // Always a new row; old ones stay as history
        VendorApplication application = new VendorApplication();
        application.setVendorId(vendor.getId());
        application.setSubmittedAt(now);
        application.setProofDocumentKey(proofKey);
        application.setSocialLink(trimToNull(data.socialLink()));
        application.setStatus(VendorApplicationStatus.PENDING);
        application = applicationRepository.save(application);

        log.info("Vendor application {} saved for vendor {} (user {})", application.getId(), vendor.getId(), userId);
        return new VendorApplicationResponse(application.getId(), application.getStatus());
    }

    // Re-checked inside the transaction: only a REJECTED vendor may apply again
    private Vendor prepareReapply(Vendor existing, VendorCategory category, Instant now) {
        if (existing.getStatus() != VendorStatus.REJECTED) {
            throw notAllowed();
        }
        if (Objects.equals(existing.getCategory().getId(), category.getId())) {
            return existing;
        }
        // Clears the persistence context, so the old copy is detached: load it again
        if (vendorRepository.changeCategoryIfRejected(existing.getId(), category, now) == 0) {
            throw notAllowed();
        }
        return vendorRepository.findById(existing.getId()).orElseThrow(VendorApplicationWriter::notAllowed);
    }

    private static Vendor newVendor(Long userId, VendorCategory category) {
        Vendor vendor = new Vendor();
        vendor.setUserId(userId);
        vendor.setCategory(category);
        return vendor;
    }

    private static DuplicateResourceException notAllowed() {
        return new DuplicateResourceException(VendorApplicationValidator.NOT_ALLOWED,
                VendorApplicationErrorCodes.VENDOR_APPLICATION_NOT_ALLOWED);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

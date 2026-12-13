package com.startmywedding.modules.vendor.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.common.storage.StoredDocument;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.response.ApplicationDetailResponse;
import com.startmywedding.modules.vendor.dto.response.ApplicationSummaryResponse;
import com.startmywedding.modules.vendor.dto.response.PreviousApplicationResponse;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.mapper.VendorMapper;
import com.startmywedding.modules.vendor.repository.VendorApplicationRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;

/**
 * Vendor applications for the admin module (SMW-105). It has no role check of its own:
 * only call it from /api/v1/admin/** endpoints.
 */
@Service
public class VendorApplicationReviewService {

    public static final String APPLICATION_NOT_FOUND = "Application not found";
    public static final String NO_PROOF = "This application has no PDF";

    // Newest first, id breaks ties so paging is stable
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "submittedAt", "id");

    private final VendorApplicationRepository applicationRepository;
    private final VendorRepository vendorRepository;
    private final UserService userService;
    private final ApplicationProofStorage proofStorage;

    public VendorApplicationReviewService(VendorApplicationRepository applicationRepository,
            VendorRepository vendorRepository, UserService userService, ApplicationProofStorage proofStorage) {
        this.applicationRepository = applicationRepository;
        this.vendorRepository = vendorRepository;
        this.userService = userService;
        this.proofStorage = proofStorage;
    }

    // A null status means all; page and size limits are checked by the controller
    @Transactional(readOnly = true)
    public PageResponse<ApplicationSummaryResponse> list(VendorApplicationStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, NEWEST_FIRST);
        Page<VendorApplication> applications = status == null
                ? applicationRepository.findAll(pageable)
                : applicationRepository.findByStatus(status, pageable);

        // All vendors of this page in one query
        List<Long> vendorIds = applications.getContent().stream()
                .map(VendorApplication::getVendorId).distinct().toList();
        Map<Long, Vendor> vendors = vendorIds.isEmpty() ? Map.of()
                : vendorRepository.findWithCategoryByIdIn(vendorIds).stream()
                        .collect(Collectors.toMap(Vendor::getId, Function.identity()));

        return PageResponse.from(applications.map(a -> toSummary(a, vendors.get(a.getVendorId()))));
    }

    @Transactional(readOnly = true)
    public ApplicationDetailResponse getDetail(Long id) {
        VendorApplication application = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(APPLICATION_NOT_FOUND));
        // The foreign key guarantees the vendor exists
        Vendor vendor = vendorRepository.findById(application.getVendorId()).orElseThrow();
        String ownerName = userService.getById(vendor.getUserId()).fullName();

        // Ids only grow, so a smaller id is an earlier application
        List<PreviousApplicationResponse> previous = applicationRepository
                .findByVendorIdOrderBySubmittedAtDesc(vendor.getId()).stream()
                .filter(a -> a.getId() < application.getId())
                .map(VendorApplicationReviewService::toPrevious)
                .toList();

        return new ApplicationDetailResponse(application.getId(), application.getStatus(),
                application.getSubmittedAt(), hasProof(application), application.getSocialLink(),
                RejectionReason.fromColumn(application.getRejectionReason()), application.getRejectionNote(),
                application.getReviewedAt(), application.getReviewedBy(),
                new ApplicationDetailResponse.Applicant(vendor.getId(), vendor.getUserId(), ownerName,
                        vendor.getBusinessName(), VendorMapper.toCategorySummary(vendor.getCategory()),
                        vendor.getDistrict(), vendor.getDescription(), vendor.getPhone(), vendor.getEmail()),
                previous);
    }

    // No transaction: the file is read after this returns. The key stays in here.
    public StoredDocument loadProof(Long id) {
        VendorApplication application = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(APPLICATION_NOT_FOUND));
        if (!hasProof(application)) {
            throw new ResourceNotFoundException(NO_PROOF);
        }
        return proofStorage.load(application.getProofDocumentKey());
    }

    /**
     * Approves the application and the vendor row. MANDATORY: the caller's transaction must also move the
     * account (VendorAccountService), otherwise the statuses would disagree.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ReviewedApplication approve(Long id, Long adminId) {
        return review(id, adminId, VendorApplicationStatus.APPROVED, VendorStatus.APPROVED, null, null);
    }

    // Same rules as approve
    @Transactional(propagation = Propagation.MANDATORY)
    public ReviewedApplication reject(Long id, Long adminId, Collection<RejectionReason> reasons, String note) {
        return review(id, adminId, VendorApplicationStatus.REJECTED, VendorStatus.REJECTED,
                RejectionReason.toColumn(reasons), note == null || note.isBlank() ? null : note.trim());
    }

    private ReviewedApplication review(Long id, Long adminId, VendorApplicationStatus status,
            VendorStatus vendorStatus, String reasons, String note) {
        // The column keeps microseconds
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        // First statement on purpose: a second admin waits here and then changes 0 rows
        if (applicationRepository.reviewIfPending(id, status, reasons, note, adminId, now) == 0) {
            if (!applicationRepository.existsById(id)) {
                throw new ResourceNotFoundException(APPLICATION_NOT_FOUND);
            }
            throw new DuplicateResourceException(VendorApplicationErrorCodes.ALREADY_REVIEWED_MESSAGE,
                    VendorApplicationErrorCodes.APPLICATION_ALREADY_REVIEWED);
        }
        Long vendorId = applicationRepository.findById(id).orElseThrow().getVendorId();
        if (vendorRepository.reviewIfPending(vendorId, vendorStatus, now) == 0) {
            throw new DuplicateResourceException(VendorApplicationErrorCodes.STATUS_CONFLICT_MESSAGE,
                    VendorApplicationErrorCodes.VENDOR_STATUS_CONFLICT);
        }
        Long userId = vendorRepository.findById(vendorId).orElseThrow().getUserId();
        return new ReviewedApplication(id, userId, status, now, RejectionReason.fromColumn(reasons), note);
    }

    private static ApplicationSummaryResponse toSummary(VendorApplication application, Vendor vendor) {
        return new ApplicationSummaryResponse(application.getId(), vendor.getBusinessName(),
                VendorMapper.toCategorySummary(vendor.getCategory()), vendor.getDistrict(), vendor.getEmail(),
                application.getSubmittedAt(), hasProof(application), application.getSocialLink(),
                application.getStatus());
    }

    private static PreviousApplicationResponse toPrevious(VendorApplication application) {
        return new PreviousApplicationResponse(application.getId(), application.getStatus(),
                application.getSubmittedAt(), hasProof(application), application.getSocialLink(),
                RejectionReason.fromColumn(application.getRejectionReason()), application.getRejectionNote(),
                application.getReviewedAt(), application.getReviewedBy());
    }

    private static boolean hasProof(VendorApplication application) {
        return application.getProofDocumentKey() != null;
    }
}

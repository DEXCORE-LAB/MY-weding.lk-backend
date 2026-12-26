package com.startmywedding.modules.vendor.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.dto.request.PackageCreateRequest;
import com.startmywedding.modules.vendor.dto.request.PackageFields;
import com.startmywedding.modules.vendor.dto.request.PackageUpdateRequest;
import com.startmywedding.modules.vendor.dto.response.VendorPackageResponse;
import com.startmywedding.modules.vendor.entity.CategoryAttribute;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.PackageEdit;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.mapper.PackageMapper;
import com.startmywedding.modules.vendor.repository.CategoryAttributeRepository;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.PackageEditRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;
import com.startmywedding.modules.vendor.service.port.PackagePlanLimit;

/**
 * A vendor managing their own packages (SMW-109). Only APPROVED vendors; another vendor's package is a 404.
 */
@Service
@Transactional
public class VendorPackageService {

    private static final Logger log = LoggerFactory.getLogger(VendorPackageService.class);

    public static final int MAX_EDITS_PER_MONTH = 2;
    public static final ZoneId MONTH_ZONE = ZoneId.of("Asia/Colombo");

    private final VendorRepository vendorRepository;
    private final VendorPackageRepository packageRepository;
    private final PackageAttributeValueRepository valueRepository;
    private final PackageEditRepository editRepository;
    private final CategoryAttributeRepository attributeRepository;
    private final PackageAttributeValidator packageValidator;
    private final PackagePlanLimit planLimit;
    private final UserService userService;
    private final Clock clock;

    @Autowired
    public VendorPackageService(VendorRepository vendorRepository, VendorPackageRepository packageRepository,
            PackageAttributeValueRepository valueRepository, PackageEditRepository editRepository,
            CategoryAttributeRepository attributeRepository, PackageAttributeValidator packageValidator,
            PackagePlanLimit planLimit, UserService userService) {
        this(vendorRepository, packageRepository, valueRepository, editRepository, attributeRepository,
                packageValidator, planLimit, userService, Clock.system(MONTH_ZONE));
    }

    // Tests pass a fixed clock to check the month window
    VendorPackageService(VendorRepository vendorRepository, VendorPackageRepository packageRepository,
            PackageAttributeValueRepository valueRepository, PackageEditRepository editRepository,
            CategoryAttributeRepository attributeRepository, PackageAttributeValidator packageValidator,
            PackagePlanLimit planLimit, UserService userService, Clock clock) {
        this.vendorRepository = vendorRepository;
        this.packageRepository = packageRepository;
        this.valueRepository = valueRepository;
        this.editRepository = editRepository;
        this.attributeRepository = attributeRepository;
        this.packageValidator = packageValidator;
        this.planLimit = planLimit;
        this.userService = userService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<VendorPackageResponse> list(Long vendorUserId) {
        Vendor vendor = approvedVendor(vendorUserId);
        List<VendorPackage> packages = packageRepository.findAllOwned(vendor.getId());
        Map<Long, List<PackageAttributeValue>> values = valuesByPackage(packages.stream().map(VendorPackage::getId)
                .toList());
        // One query for all couples of the private packages
        Map<Long, CoupleNames> names = userService.findCoupleNamesByIds(packages.stream()
                .filter(VendorPackageService::isForACouple)
                .map(VendorPackage::getCustomForCoupleId)
                .distinct()
                .toList());
        return packages.stream()
                .map(p -> PackageMapper.toVendorPackage(p, values.getOrDefault(p.getId(), List.of()), editsLeft(p),
                        isForACouple(p) ? names.get(p.getCustomForCoupleId()) : null))
                .toList();
    }

    @Transactional(readOnly = true)
    public VendorPackageResponse get(Long vendorUserId, Long packageId) {
        Vendor vendor = approvedVendor(vendorUserId);
        return toResponse(owned(packageId, vendor));
    }

    public VendorPackageResponse create(Long vendorUserId, PackageCreateRequest request) {
        // Row lock: a second create for this vendor waits here until we commit
        Vendor vendor = vendorRepository.findByUserIdForUpdate(vendorUserId)
                .filter(v -> v.getStatus() == VendorStatus.APPROVED)
                .orElseThrow(VendorPackageService::notApproved);

        List<PackageAttributeInput> inputs = packageValidator.validate(request, categoryAttributes(vendor),
                vendor.getId());

        if (request.visibility() == PackageVisibility.PUBLIC) {
            int limit = planLimit.maxPublicPackages(vendor.getId());
            if (packageRepository.countPublicByVendorId(vendor.getId()) >= limit) {
                throw new BadRequestException(PackageErrorCodes.LIMIT_MESSAGE.formatted(limit),
                        PackageErrorCodes.PACKAGE_LIMIT_REACHED);
            }
        }

        VendorPackage pkg = new VendorPackage();
        pkg.setVendor(vendor);
        pkg.setVisibility(request.visibility());
        pkg.setCustomForCoupleId(request.visibility() == PackageVisibility.PRIVATE ? request.coupleUserId() : null);
        pkg.setStatus(PackageStatus.DRAFT);
        pkg.setDisplayOrder(packageRepository.findMaxDisplayOrder(vendor.getId()) + 1);
        applyFields(pkg, request);
        pkg = packageRepository.saveAndFlush(pkg);
        saveValues(pkg, inputs);

        log.info("Vendor {} created package {} ({})", vendor.getId(), pkg.getId(), pkg.getVisibility());
        return toResponse(pkg);
    }

    public VendorPackageResponse update(Long vendorUserId, Long packageId, PackageUpdateRequest request) {
        Vendor vendor = approvedVendor(vendorUserId);
        // Row lock: two edits of one package can't both pass the monthly count
        VendorPackage pkg = packageRepository.findOwnedForUpdate(packageId, vendor.getId())
                .orElseThrow(VendorPackageService::notFound);
        checkNotLocked(pkg);

        boolean counted = isEditCounted(pkg);
        if (counted && editsThisMonth(pkg) >= MAX_EDITS_PER_MONTH) {
            throw new BadRequestException(PackageErrorCodes.EDIT_LIMIT_MESSAGE.formatted(MAX_EDITS_PER_MONTH),
                    PackageErrorCodes.PACKAGE_EDIT_LIMIT_REACHED);
        }

        List<PackageAttributeInput> inputs = packageValidator.validate(request, categoryAttributes(vendor),
                vendor.getId());

        applyFields(pkg, request);
        pkg = packageRepository.saveAndFlush(pkg);
        valueRepository.deleteByPackageId(pkg.getId());
        saveValues(pkg, inputs);
        if (counted) {
            PackageEdit edit = new PackageEdit();
            edit.setVendorPackage(pkg);
            editRepository.saveAndFlush(edit);
        }

        log.info("Vendor {} updated package {} (counted edit: {})", vendor.getId(), pkg.getId(), counted);
        return toResponse(pkg);
    }

    public void delete(Long vendorUserId, Long packageId) {
        Vendor vendor = approvedVendor(vendorUserId);
        VendorPackage pkg = packageRepository.findOwnedForUpdate(packageId, vendor.getId())
                .orElseThrow(VendorPackageService::notFound);
        checkNotLocked(pkg);

        // Soft delete: the row stays for PackageLookup and old bookings
        pkg.setDeletedAt(clock.instant());
        packageRepository.saveAndFlush(pkg);
        log.info("Vendor {} deleted package {}", vendor.getId(), pkg.getId());
    }

    // Allowed on locked packages too; never counts as an edit
    public VendorPackageResponse publish(Long vendorUserId, Long packageId) {
        Vendor vendor = approvedVendor(vendorUserId);
        VendorPackage pkg = owned(packageId, vendor);
        if (pkg.getStatus() != PackageStatus.PUBLISHED) {
            pkg.setStatus(PackageStatus.PUBLISHED);
            pkg = packageRepository.saveAndFlush(pkg);
            log.info("Vendor {} published package {}", vendor.getId(), pkg.getId());
        }
        return toResponse(pkg);
    }

    // A draft was never live, so it just stays a draft
    public VendorPackageResponse unpublish(Long vendorUserId, Long packageId) {
        Vendor vendor = approvedVendor(vendorUserId);
        VendorPackage pkg = owned(packageId, vendor);
        if (pkg.getStatus() == PackageStatus.PUBLISHED) {
            pkg.setStatus(PackageStatus.UNPUBLISHED);
            pkg = packageRepository.saveAndFlush(pkg);
            log.info("Vendor {} unpublished package {}", vendor.getId(), pkg.getId());
        }
        return toResponse(pkg);
    }

    // ---- rules ----

    private Vendor approvedVendor(Long vendorUserId) {
        return vendorRepository.findByUserId(vendorUserId)
                .filter(v -> v.getStatus() == VendorStatus.APPROVED)
                .orElseThrow(VendorPackageService::notApproved);
    }

    private VendorPackage owned(Long packageId, Vendor vendor) {
        return packageRepository.findOwned(packageId, vendor.getId()).orElseThrow(VendorPackageService::notFound);
    }

    private static void checkNotLocked(VendorPackage pkg) {
        if (pkg.isLocked()) {
            throw new BadRequestException(PackageErrorCodes.LOCKED_MESSAGE, PackageErrorCodes.PACKAGE_LOCKED);
        }
    }

    // LP: only public packages that have been live count; drafts and private ones don't
    private static boolean isEditCounted(VendorPackage pkg) {
        return pkg.getVisibility() == PackageVisibility.PUBLIC && pkg.getStatus() != PackageStatus.DRAFT;
    }

    // This calendar month in Asia/Colombo: [first day 00:00, first day of next month 00:00)
    private long editsThisMonth(VendorPackage pkg) {
        ZonedDateTime start = ZonedDateTime.now(clock.withZone(MONTH_ZONE)).withDayOfMonth(1)
                .truncatedTo(ChronoUnit.DAYS);
        Instant from = start.toInstant();
        Instant to = start.plusMonths(1).toInstant();
        return editRepository.countEdits(pkg.getId(), from, to);
    }

    // Null when edits aren't counted for this package
    private Integer editsLeft(VendorPackage pkg) {
        if (!isEditCounted(pkg)) {
            return null;
        }
        return (int) Math.max(0, MAX_EDITS_PER_MONTH - editsThisMonth(pkg));
    }

    // ---- helpers ----

    private List<CategoryAttribute> categoryAttributes(Vendor vendor) {
        return attributeRepository.findByCategoryIdOrderByDisplayOrderAsc(vendor.getCategory().getId());
    }

    private static void applyFields(VendorPackage pkg, PackageFields fields) {
        pkg.setName(fields.name().trim());
        String description = fields.description();
        pkg.setDescription(description == null || description.isBlank() ? null : description.trim());
        pkg.setPrice(fields.price());
        pkg.setAdvancePercent(fields.advancePercent());
    }

    private void saveValues(VendorPackage pkg, List<PackageAttributeInput> inputs) {
        for (PackageAttributeInput input : inputs) {
            PackageAttributeValue value = new PackageAttributeValue();
            value.setVendorPackage(pkg);
            value.setAttribute(input.attribute());
            value.setAttrValue(input.value());
            valueRepository.save(value);
        }
        valueRepository.flush();
    }

    private VendorPackageResponse toResponse(VendorPackage pkg) {
        List<PackageAttributeValue> values = valueRepository.findByPackageIds(List.of(pkg.getId()));
        return PackageMapper.toVendorPackage(pkg, values, editsLeft(pkg), coupleNames(pkg));
    }

    // SMW-134: the couple of a private package; null for public ones and for a couple whose account is gone
    private CoupleNames coupleNames(VendorPackage pkg) {
        if (!isForACouple(pkg)) {
            return null;
        }
        return userService.findCoupleNames(pkg.getCustomForCoupleId()).orElse(null);
    }

    private static boolean isForACouple(VendorPackage pkg) {
        return pkg.getVisibility() == PackageVisibility.PRIVATE && pkg.getCustomForCoupleId() != null;
    }

    private Map<Long, List<PackageAttributeValue>> valuesByPackage(List<Long> packageIds) {
        if (packageIds.isEmpty()) {
            return Map.of();
        }
        return valueRepository.findByPackageIds(packageIds).stream()
                .collect(Collectors.groupingBy(v -> v.getVendorPackage().getId()));
    }

    private static ForbiddenException notApproved() {
        return new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE, PackageErrorCodes.VENDOR_NOT_APPROVED);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(PackageErrorCodes.NOT_FOUND_MESSAGE);
    }
}

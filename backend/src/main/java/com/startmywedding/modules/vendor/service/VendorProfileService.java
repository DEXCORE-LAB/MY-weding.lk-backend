package com.startmywedding.modules.vendor.service;

import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.modules.vendor.dto.request.VendorProfileUpdateRequest;
import com.startmywedding.modules.vendor.dto.response.VendorMeResponse;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.mapper.VendorMapper;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

/**
 * Write side of the vendor's own business profile (SMW-121). Name, category, email and status are never
 * changed here: a name change needs admin review (backlog), and category can't change at all.
 */
@Service
@Transactional
public class VendorProfileService {

    private static final Logger log = LoggerFactory.getLogger(VendorProfileService.class);

    private final VendorRepository vendorRepository;
    private final Validator validator;

    public VendorProfileService(VendorRepository vendorRepository, Validator validator) {
        this.vendorRepository = vendorRepository;
        this.validator = validator;
    }

    // Only the caller's own vendor row: the user id comes from the token, never from the request
    public VendorMeResponse updateMine(Long userId, VendorProfileUpdateRequest request) {
        Vendor vendor = vendorRepository.findByUserId(userId)
                .filter(v -> v.getStatus() == VendorStatus.APPROVED)
                .orElseThrow(() -> new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE,
                        PackageErrorCodes.VENDOR_NOT_APPROVED));

        // After the 403 check, so a blocked vendor never learns about field rules
        Set<ConstraintViolation<VendorProfileUpdateRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        vendor.setDescription(trimToNull(request.description()));
        vendor.setPhone(request.phone().trim());
        vendor.setDistrict(request.district());
        vendor.setAddress(trimToNull(request.address()));
        vendor.setWebsiteUrl(trimToNull(request.websiteUrl()));
        vendor.setFacebookUrl(trimToNull(request.facebookUrl()));
        vendor.setInstagramUrl(trimToNull(request.instagramUrl()));
        vendorRepository.saveAndFlush(vendor);

        log.info("Vendor {} updated their business profile", vendor.getId());
        return VendorMapper.toMe(vendor);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

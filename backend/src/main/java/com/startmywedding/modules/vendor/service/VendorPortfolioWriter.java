package com.startmywedding.modules.vendor.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorPortfolioPhoto;
import com.startmywedding.modules.vendor.entity.VendorStatus;
import com.startmywedding.modules.vendor.repository.VendorPortfolioPhotoRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

/**
 * The database part of portfolio uploads and deletes (SMW-122), each in one transaction.
 * All by the vendor's USER id from the token.
 */
@Service
@Transactional
public class VendorPortfolioWriter {

    private static final Logger log = LoggerFactory.getLogger(VendorPortfolioWriter.class);

    private final VendorRepository vendorRepository;
    private final VendorPortfolioPhotoRepository photoRepository;
    private final ApplicationEventPublisher events;

    public VendorPortfolioWriter(VendorRepository vendorRepository, VendorPortfolioPhotoRepository photoRepository,
            ApplicationEventPublisher events) {
        this.vendorRepository = vendorRepository;
        this.photoRepository = photoRepository;
        this.events = events;
    }

    // 403 first, then a quick limit check before the file is stored; add() checks again with the lock
    @Transactional(readOnly = true)
    public void checkCanAdd(Long vendorUserId) {
        Vendor vendor = approved(vendorRepository.findByUserId(vendorUserId).orElse(null));
        checkLimit(vendor);
    }

    public VendorPortfolioPhoto add(Long vendorUserId, String storageKey, String caption) {
        // Locks the vendor row until commit, so two uploads at the same moment can't pass 12 together
        Vendor vendor = approved(vendorRepository.findByUserIdForUpdate(vendorUserId).orElse(null));
        checkLimit(vendor);

        VendorPortfolioPhoto photo = new VendorPortfolioPhoto();
        photo.setVendorId(vendor.getId());
        photo.setStorageKey(storageKey);
        photo.setCaption(caption);
        photoRepository.saveAndFlush(photo);
        log.info("Vendor {} added portfolio photo {}", vendor.getId(), photo.getId());
        return photo;
    }

    public void delete(Long vendorUserId, Long photoId) {
        // Same lock, so two deletes of one photo give 204 and then 404
        Vendor vendor = approved(vendorRepository.findByUserIdForUpdate(vendorUserId).orElse(null));
        VendorPortfolioPhoto photo = photoRepository.findByIdAndVendorId(photoId, vendor.getId())
                .orElseThrow(() -> new ResourceNotFoundException(PortfolioErrorCodes.NOT_FOUND_MESSAGE));
        photoRepository.delete(photo);
        events.publishEvent(new PortfolioPhotoDeletedEvent(photo.getId(), photo.getStorageKey()));
        log.info("Vendor {} deleted portfolio photo {}", vendor.getId(), photoId);
    }

    // No vendor row counts as not approved, like the package endpoints
    private static Vendor approved(Vendor vendor) {
        if (vendor == null || vendor.getStatus() != VendorStatus.APPROVED) {
            throw new ForbiddenException(PackageErrorCodes.NOT_APPROVED_MESSAGE, PackageErrorCodes.VENDOR_NOT_APPROVED);
        }
        return vendor;
    }

    private void checkLimit(Vendor vendor) {
        if (photoRepository.countByVendorId(vendor.getId()) >= PortfolioErrorCodes.MAX_PHOTOS) {
            throw new BadRequestException(PortfolioErrorCodes.LIMIT_MESSAGE, PortfolioErrorCodes.PORTFOLIO_LIMIT_REACHED);
        }
    }
}

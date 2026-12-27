package com.startmywedding.modules.vendor.service;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.vendor.dto.request.PortfolioCaption;
import com.startmywedding.modules.vendor.dto.response.PortfolioPhotoResponse;
import com.startmywedding.modules.vendor.entity.VendorPortfolioPhoto;
import com.startmywedding.modules.vendor.repository.VendorPortfolioPhotoRepository;
import com.startmywedding.modules.vendor.repository.VendorRepository;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

/**
 * A vendor's portfolio photos (SMW-122). Upload has no transaction on purpose: the file is stored outside it,
 * and the cleanup must also run when the commit fails. VendorPortfolioWriter does the saving.
 */
@Service
public class VendorPortfolioService {

    static final String FOLDER = "portfolio";

    private final VendorRepository vendorRepository;
    private final VendorPortfolioPhotoRepository photoRepository;
    private final VendorPortfolioWriter writer;
    private final PortfolioFileCleaner fileCleaner;
    private final FileStorageService fileStorageService;
    private final Validator validator;

    public VendorPortfolioService(VendorRepository vendorRepository, VendorPortfolioPhotoRepository photoRepository,
            VendorPortfolioWriter writer, PortfolioFileCleaner fileCleaner, FileStorageService fileStorageService,
            Validator validator) {
        this.vendorRepository = vendorRepository;
        this.photoRepository = photoRepository;
        this.writer = writer;
        this.fileCleaner = fileCleaner;
        this.fileStorageService = fileStorageService;
        this.validator = validator;
    }

    // Public: only APPROVED vendors, like GET /vendors/{id}
    @Transactional(readOnly = true)
    public List<PortfolioPhotoResponse> list(Long vendorId) {
        vendorRepository.findApprovedById(vendorId)
                .orElseThrow(() -> new ResourceNotFoundException(VendorQueryService.VENDOR_NOT_FOUND));
        return photoRepository.findByVendorIdOrderByCreatedAtAscIdAsc(vendorId).stream()
                .map(this::toResponse)
                .toList();
    }

    public PortfolioPhotoResponse upload(Long vendorUserId, MultipartFile file, String caption) {
        // 403, then 400 PORTFOLIO_LIMIT_REACHED, before anything is stored
        writer.checkCanAdd(vendorUserId);
        String cleanCaption = validCaption(caption);
        // 400 for an empty file, a wrong type (checked by bytes) or over 5MB
        String key = fileStorageService.upload(file, FOLDER);
        VendorPortfolioPhoto photo;
        try {
            photo = writer.add(vendorUserId, key, cleanCaption);
        } catch (RuntimeException ex) {
            // Limit reached under the lock or the save failed: the rollback can't undo the upload
            fileCleaner.deleteUnsaved(key);
            throw ex;
        }
        // Outside the try: the row is saved, so its file must stay
        return toResponse(photo);
    }

    public void delete(Long vendorUserId, Long photoId) {
        writer.delete(vendorUserId, photoId);
    }

    // Trimmed; blank means no caption (saved as null)
    private String validCaption(String caption) {
        String trimmed = caption == null ? null : caption.strip();
        String clean = trimmed == null || trimmed.isEmpty() ? null : trimmed;
        Set<ConstraintViolation<PortfolioCaption>> violations = validator.validate(new PortfolioCaption(clean));
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return clean;
    }

    private PortfolioPhotoResponse toResponse(VendorPortfolioPhoto photo) {
        return new PortfolioPhotoResponse(photo.getId(), fileStorageService.getUrl(photo.getStorageKey()),
                photo.getCaption(), photo.getCreatedAt());
    }
}

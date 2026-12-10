package com.startmywedding.modules.vendor.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.service.port.ApplicationProofStorage;
import com.startmywedding.modules.vendor.service.port.VendorApplicantGateway;

/**
 * Runs a vendor application submission (SMW-96). No transaction here on purpose: the upload must stay
 * outside it, and the cleanup must run after a failed commit. VendorApplicationWriter does the saving.
 * Order: token check, 409 check, validation, upload, save; never log the token.
 */
@Service
public class VendorApplicationSubmitService {

    private static final Logger log = LoggerFactory.getLogger(VendorApplicationSubmitService.class);

    private final VendorApplicantGateway gateway;
    private final VendorApplicationValidator validator;
    private final ApplicationProofStorage storage;
    private final VendorApplicationWriter writer;

    public VendorApplicationSubmitService(VendorApplicantGateway gateway, VendorApplicationValidator validator,
            ApplicationProofStorage storage, VendorApplicationWriter writer) {
        this.gateway = gateway;
        this.validator = validator;
        this.storage = storage;
        this.writer = writer;
    }

    public VendorApplicationResponse submit(String token, VendorApplicationRequest request, MultipartFile proof) {
        // Missing header gets the same 401 as a wrong token
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException(VendorApplicationErrorCodes.INVALID_TOKEN_MESSAGE,
                    VendorApplicationErrorCodes.APPLICATION_TOKEN_INVALID);
        }
        Long userId = gateway.requireApplicant(token);
        validator.checkCanApply(userId);
        ApplicationSubmission submission = validator.validate(request, proof);

        // Only a real PDF gets here; the validator already refused anything else
        String key = submission.hasProofFile() ? storage.storePrivate(proof) : null;
        try {
            return writer.write(token, submission, key);
        } catch (RuntimeException ex) {
            deleteQuietly(key);
            throw ex;
        }
    }

    // The rollback can't undo the upload; a failed delete only leaves an orphan file
    private void deleteQuietly(String key) {
        if (key == null) {
            return;
        }
        try {
            storage.delete(key);
        } catch (RuntimeException deleteError) {
            log.warn("Could not delete proof file {} after a failed application: {}", key,
                    deleteError.getClass().getSimpleName());
        }
    }
}

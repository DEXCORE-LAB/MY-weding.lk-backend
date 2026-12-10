package com.startmywedding.modules.vendor.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.modules.vendor.dto.request.VendorApplicationRequest;
import com.startmywedding.modules.vendor.dto.response.VendorApplicationResponse;
import com.startmywedding.modules.vendor.service.VendorApplicationSubmitService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Encoding;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Vendor application form (SMW-96). Public POST (see PublicEndpoints): the vendor can't log in yet,
 * the one-time token from /auth/verify-email is the proof. All checks run in the service.
 */
@Tag(name = "Vendor applications", description = "Vendor sign-up: submit the business details and proof")
@RestController
@RequestMapping("/api/v1/vendor-applications")
public class VendorApplicationController {

    static final String TOKEN_HEADER = "X-Vendor-Application-Token";

    private final VendorApplicationSubmitService submitService;

    public VendorApplicationController(VendorApplicationSubmitService submitService) {
        this.submitService = submitService;
    }

    // Header and parts are optional here, so a missing one gets our 401 / fieldErrors, not Spring's 400
    @Operation(summary = "Submit a vendor application",
            description = "multipart/form-data: 'data' = JSON (send it as a Blob with type application/json), "
                    + "'proof' = optional PDF up to 10 MB (leave the part out when no file is chosen). "
                    + "A PDF or a socialLink is required.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                    encoding = @Encoding(name = "data", contentType = MediaType.APPLICATION_JSON_VALUE))))
    @ApiResponse(responseCode = "201", description = "Application saved, status PENDING")
    @ApiResponse(responseCode = "400", description = "fieldErrors (fields, category, district, proof)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "APPLICATION_TOKEN_INVALID",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "VENDOR_APPLICATION_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "413", description = "FILE_TOO_LARGE",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public VendorApplicationResponse submit(
            @Parameter(description = "applicationToken from POST /api/v1/auth/verify-email")
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestPart(value = "data", required = false) VendorApplicationRequest data,
            @Parameter(description = "Proof PDF, max 10 MB",
                    content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                            schema = @Schema(type = "string", format = "binary")))
            @RequestPart(value = "proof", required = false) MultipartFile proof) {
        return submitService.submit(token, data, proof);
    }
}

package com.startmywedding.modules.gallery.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.gallery.dto.request.GalleryPostRequest;
import com.startmywedding.modules.gallery.dto.response.CoupleGalleryPostResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPhotoResponse;
import com.startmywedding.modules.gallery.service.CoupleGalleryService;
import com.startmywedding.modules.gallery.service.GalleryPhotoService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's own gallery post (SMW-137). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 */
@Tag(name = "Couple: gallery", description = "The couple's one gallery post and its photos (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/gallery")
public class CoupleGalleryController {

    private final CoupleGalleryService galleryService;
    private final GalleryPhotoService photoService;

    public CoupleGalleryController(CoupleGalleryService galleryService, GalleryPhotoService photoService) {
        this.galleryService = galleryService;
        this.photoService = photoService;
    }

    @Operation(summary = "The couple's post: the public version, and the one that is waiting or rejected",
            description = "Always 200. Without a post, published and submission are null. postId is null until a "
                    + "version is approved. unusedPhotos are uploads that are in no version; they count towards "
                    + "the limit of 20.")
    @ApiResponse(responseCode = "200", description = "The post, and if the couple can create or edit it now")
    @GetMapping("/post")
    public CoupleGalleryPostResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
        return galleryService.get(user.id());
    }

    @Operation(summary = "Create or edit the post; it always waits for an admin",
            description = "Replaces a version that was waiting or rejected. The public version doesn't change until "
                    + "an admin approves. Names, wedding date and district are copied from the account. "
                    + "Uploaded photos that no version uses are deleted.")
    @ApiResponse(responseCode = "200", description = "The post with the new submission")
    @ApiResponse(responseCode = "400", description = "fieldErrors: style, story or photoIds. "
            + "Or code GALLERY_PHOTO_INVALID: not the couple's photo, deleted, or listed twice",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "GALLERY_BOOKING_REQUIRED, GALLERY_WEDDING_DETAILS_REQUIRED or "
            + "GALLERY_NAMES_REQUIRED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/post")
    public CoupleGalleryPostResponse save(@Valid @RequestBody GalleryPostRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return galleryService.save(user.id(), request);
    }

    @Operation(summary = "Delete the post with its photos and any waiting edit, at once")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "The couple has no post",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/post")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user) {
        galleryService.delete(user.id());
    }

    // The part is optional here, so a missing one gets our "File is empty"
    @Operation(summary = "Upload one photo for the post",
            description = "multipart/form-data with 'file': JPEG, PNG or WebP, up to 5MB. Nobody else sees it until "
                    + "it's in an approved post. A couple can store up to 20 photos, "
                    + "unused ones included.")
    @ApiResponse(responseCode = "201", description = "The photo's id, to use in PUT /post")
    @ApiResponse(responseCode = "400", description = "No file, not an allowed image, or over 5MB",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "GALLERY_PHOTO_LIMIT",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "413", description = "FILE_TOO_LARGE: over 10MB",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping(path = "/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public GalleryPhotoResponse upload(@RequestPart(name = "file", required = false) MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return photoService.upload(user.id(), file);
    }

    @Operation(summary = "Delete an uploaded photo that isn't part of the post")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(responseCode = "404", description = "Not found, or another couple's photo",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "GALLERY_PHOTO_IN_USE",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/photos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhoto(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        photoService.delete(user.id(), id);
    }
}

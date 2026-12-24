package com.startmywedding.modules.gallery.mapper;

import java.util.Map;

import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.dto.response.CoupleGalleryPostResponse;
import com.startmywedding.modules.gallery.dto.response.GalleryPhotoResponse;
import com.startmywedding.modules.gallery.entity.GalleryPhoto;
import com.startmywedding.modules.gallery.entity.GalleryPostVersion;

// For the couple and the admin only. The public page has its own DTOs without review details.
public final class GalleryMapper {

    private GalleryMapper() {
    }

    // photos: at least the version's own photos, by id
    public static CoupleGalleryPostResponse.Version toVersion(GalleryPostVersion version,
            Map<Long, GalleryPhoto> photos, FileStorageService storage) {
        return new CoupleGalleryPostResponse.Version(version.getId(), version.getStatus(), version.getBrideName(),
                version.getGroomName(), version.getWeddingDate(), version.getDistrict(), version.getStyle(),
                version.getStory(),
                version.getPhotoIds().stream().map(id -> toPhoto(photos.get(id), storage)).toList(),
                version.getCreatedAt(), version.getRejectReason());
    }

    public static GalleryPhotoResponse toPhoto(GalleryPhoto photo, FileStorageService storage) {
        return new GalleryPhotoResponse(photo.getId(), storage.getUrl(photo.getStorageKey()));
    }
}

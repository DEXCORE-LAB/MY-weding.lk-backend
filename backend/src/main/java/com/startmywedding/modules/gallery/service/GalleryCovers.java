package com.startmywedding.modules.gallery.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.startmywedding.common.storage.FileStorageService;
import com.startmywedding.modules.gallery.entity.GalleryPostVersion;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository;
import com.startmywedding.modules.gallery.repository.GalleryPostVersionRepository.Cover;

// Cover URLs for a page of versions in one query, by version id
@Component
public class GalleryCovers {

    private final GalleryPostVersionRepository versionRepository;
    private final FileStorageService fileStorageService;

    public GalleryCovers(GalleryPostVersionRepository versionRepository, FileStorageService fileStorageService) {
        this.versionRepository = versionRepository;
        this.fileStorageService = fileStorageService;
    }

    public Map<Long, String> urls(List<GalleryPostVersion> versions) {
        if (versions.isEmpty()) {
            return Map.of();
        }
        return versionRepository.findCovers(versions.stream().map(GalleryPostVersion::getId).toList()).stream()
                .collect(Collectors.toMap(Cover::versionId, cover -> fileStorageService.getUrl(cover.storageKey())));
    }
}

package com.startmywedding.modules.gallery.event;

import java.util.List;

// Photo rows are being deleted; their files go after the commit (GalleryFileCleaner)
public record GalleryPhotosDeletedEvent(List<String> storageKeys) {
}

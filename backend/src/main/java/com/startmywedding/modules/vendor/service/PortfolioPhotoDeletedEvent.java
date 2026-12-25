package com.startmywedding.modules.vendor.service;

// A portfolio photo row is being deleted; its file goes after the commit (PortfolioFileCleaner)
public record PortfolioPhotoDeletedEvent(Long photoId, String storageKey) {
}

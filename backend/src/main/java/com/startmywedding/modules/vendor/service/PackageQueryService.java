package com.startmywedding.modules.vendor.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.vendor.dto.response.PackageWithVendorResponse;
import com.startmywedding.modules.vendor.entity.PackageAttributeValue;
import com.startmywedding.modules.vendor.entity.VendorPackage;
import com.startmywedding.modules.vendor.mapper.PackageMapper;
import com.startmywedding.modules.vendor.repository.PackageAttributeValueRepository;
import com.startmywedding.modules.vendor.repository.VendorPackageRepository;

/**
 * What couples and visitors can see of packages (SMW-109): compare and the couple's private list.
 */
@Service
@Transactional(readOnly = true)
public class PackageQueryService {

    private final VendorPackageRepository packageRepository;
    private final PackageAttributeValueRepository valueRepository;

    public PackageQueryService(VendorPackageRepository packageRepository,
            PackageAttributeValueRepository valueRepository) {
        this.packageRepository = packageRepository;
        this.valueRepository = valueRepository;
    }

    // In the order asked for, a repeated id once. One hidden or unknown id fails the whole request.
    // coupleUserId is null when the caller isn't a logged-in couple. The controller checks the 1-4 limit.
    public List<PackageWithVendorResponse> compare(List<Long> ids, Long coupleUserId) {
        Set<Long> wanted = new LinkedHashSet<>(ids);
        Map<Long, VendorPackage> visible = packageRepository.findVisibleByIds(wanted, coupleUserId).stream()
                .collect(Collectors.toMap(VendorPackage::getId, Function.identity()));
        if (visible.size() != wanted.size()) {
            throw new ResourceNotFoundException(PackageErrorCodes.NOT_FOUND_MESSAGE);
        }
        return toResponses(wanted.stream().map(visible::get).toList());
    }

    // Private, published packages made for this couple, from approved vendors
    public List<PackageWithVendorResponse> listPrivate(Long coupleUserId) {
        return toResponses(packageRepository.findPrivatePublishedForCouple(coupleUserId));
    }

    // All category values in one query
    private List<PackageWithVendorResponse> toResponses(List<VendorPackage> packages) {
        if (packages.isEmpty()) {
            return List.of();
        }
        List<Long> ids = packages.stream().map(VendorPackage::getId).toList();
        Map<Long, List<PackageAttributeValue>> valuesByPackage = valueRepository.findByPackageIds(ids).stream()
                .collect(Collectors.groupingBy(v -> v.getVendorPackage().getId()));
        return packages.stream()
                .map(p -> PackageMapper.toPackageWithVendor(p, valuesByPackage.getOrDefault(p.getId(), List.of())))
                .toList();
    }
}

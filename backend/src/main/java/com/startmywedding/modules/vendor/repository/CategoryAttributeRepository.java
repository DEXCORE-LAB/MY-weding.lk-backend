package com.startmywedding.modules.vendor.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.vendor.entity.CategoryAttribute;

/**
 * Only the vendor module uses this.
 */
public interface CategoryAttributeRepository extends JpaRepository<CategoryAttribute, Long> {

    List<CategoryAttribute> findByCategoryIdOrderByDisplayOrderAsc(Long categoryId);

    // All attributes of several categories in one query, for GET /categories.
    List<CategoryAttribute> findByCategoryIdInOrderByDisplayOrderAsc(Collection<Long> categoryIds);
}

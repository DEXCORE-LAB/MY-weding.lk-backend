package com.startmywedding.modules.task.repository;

import java.math.BigDecimal;

/**
 * A sum of money for one budget category. A null category id means uncategorised tasks.
 */
public interface CategoryAmount {

    Long getBudgetCategoryId();

    BigDecimal getTotal();
}

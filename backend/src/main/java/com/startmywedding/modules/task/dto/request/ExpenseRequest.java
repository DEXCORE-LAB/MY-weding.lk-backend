package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/couple/budget/expenses. PUT replaces everything:
 * paidOn or note left out are cleared. Only for costs that aren't on a vendor task (LP).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExpenseRequest(
        @Schema(description = "Id of one of the couple's budget categories")
        @NotNull Long budgetCategoryId,

        @Schema(description = "Trimmed before saving", example = "Poruwa ceremony items")
        @NotBlank @Size(max = 120) String title,

        @Schema(description = "In LKR, more than 0", example = "12500.00")
        @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 10, fraction = 2)
        BigDecimal amount,

        @Schema(description = "When it was (or will be) paid; future dates are fine", example = "2027-02-14")
        LocalDate paidOn,

        @Schema(description = "Trimmed; blank is saved as no note")
        @Size(max = 500) String note) {
}

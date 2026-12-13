package com.startmywedding.modules.admin.dto.request;

import java.util.Set;

import com.startmywedding.modules.vendor.entity.RejectionReason;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// A Set, so the same reason twice counts once
@NoteRequiredForOther
public record RejectApplicationRequest(
        @NotEmpty Set<@NotNull RejectionReason> reasons,
        @Size(max = 500) String note) {
}

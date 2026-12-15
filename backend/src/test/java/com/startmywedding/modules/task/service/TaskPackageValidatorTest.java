package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.vendor.dto.response.CategoryResponse;
import com.startmywedding.modules.vendor.service.PackageForTask;
import com.startmywedding.modules.vendor.service.PackageLookup;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// One test per rule, with the vendor module mocked
@ExtendWith(MockitoExtension.class)
class TaskPackageValidatorTest {

    private static final long COUPLE_ID = 7L;
    private static final long PACKAGE_ID = 40L;
    private static final long PHOTOGRAPHER_ID = 2L;
    private static final long FLORIST_ID = 5L;

    @Mock
    private PackageLookup packageLookup;

    @Mock
    private VendorQueryService vendorQueryService;

    @InjectMocks
    private TaskPackageValidator validator;

    @Test
    void goodPackageIsReturned() {
        PackageForTask photoPackage = found(true, false, true);
        activeCategories();

        assertThat(validator.check(task(PHOTOGRAPHER_ID), COUPLE_ID, PACKAGE_ID)).isSameAs(photoPackage);
    }

    @Test
    void theGivenCoupleIsPassedToTheLookup() {
        found(true, false, true);
        activeCategories();

        validator.check(task(PHOTOGRAPHER_ID), COUPLE_ID, PACKAGE_ID);

        verify(packageLookup).findForTask(PACKAGE_ID, COUPLE_ID);
    }

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = "NO_VENDOR", mode = EnumSource.Mode.EXCLUDE)
    void everyOtherStatusIsRefusedBeforeTheLookup(TaskStatus status) {
        Task task = task(PHOTOGRAPHER_ID);
        task.setStatus(status);

        assertRefused(() -> validator.check(task, COUPLE_ID, PACKAGE_ID),
                "TASK_PACKAGE_CHANGE_NOT_ALLOWED", "The package can't be changed at this stage");
        verifyNoInteractions(packageLookup);
    }

    @Test
    void emptyLookupIs404() {
        when(packageLookup.findForTask(PACKAGE_ID, COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> validator.check(task(PHOTOGRAPHER_ID), COUPLE_ID, PACKAGE_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Package not found");
    }

    @Test
    void unpublishedPackageIsRefused() {
        found(false, false, true);
        assertNotAvailable();
    }

    @Test
    void deletedPackageIsRefusedEvenIfStillPublished() {
        found(true, true, true);
        assertNotAvailable();
    }

    @Test
    void packageOfNotApprovedVendorIsRefused() {
        found(true, false, false);
        assertNotAvailable();
    }

    @Test
    void differentCategoryIsRefused() {
        found(true, false, true);
        activeCategories();

        assertRefused(() -> validator.check(task(FLORIST_ID), COUPLE_ID, PACKAGE_ID),
                "PACKAGE_CATEGORY_MISMATCH", "This package is for a different vendor category");
    }

    @Test
    void taskWithoutCategoryIsRefusedAndNotFilledIn() {
        found(true, false, true);
        Task task = task(null);

        assertRefused(() -> validator.check(task, COUPLE_ID, PACKAGE_ID),
                "PACKAGE_CATEGORY_MISMATCH", "Choose a vendor category for this task first");
        assertThat(task.getVendorCategoryId()).isNull();
    }

    @Test
    void switchedOffCategoryIsRefused() {
        found(true, false, true);
        // PHOTOGRAPHER isn't listed any more
        when(vendorQueryService.listCategories()).thenReturn(List.of(category(FLORIST_ID, "FLORIST")));

        assertRefused(() -> validator.check(task(PHOTOGRAPHER_ID), COUPLE_ID, PACKAGE_ID),
                "PACKAGE_CATEGORY_MISMATCH", "This package is for a different vendor category");
    }

    // ---- helpers ----

    private void assertNotAvailable() {
        assertRefused(() -> validator.check(task(PHOTOGRAPHER_ID), COUPLE_ID, PACKAGE_ID),
                "PACKAGE_NOT_AVAILABLE", "This package isn't available");
    }

    private static void assertRefused(ThrowingCallable call, String code, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo(code))
                .hasMessage(message);
    }

    private PackageForTask found(boolean published, boolean deleted, boolean vendorApproved) {
        PackageForTask result = new PackageForTask(PACKAGE_ID, 3L, "Lanka Studio", "PHOTOGRAPHER", "Gold Album",
                new BigDecimal("150000.00"), published, deleted, vendorApproved);
        when(packageLookup.findForTask(PACKAGE_ID, COUPLE_ID)).thenReturn(Optional.of(result));
        return result;
    }

    private void activeCategories() {
        when(vendorQueryService.listCategories()).thenReturn(List.of(
                category(PHOTOGRAPHER_ID, "PHOTOGRAPHER"), category(FLORIST_ID, "FLORIST")));
    }

    private static CategoryResponse category(long id, String code) {
        return new CategoryResponse(id, code, code, null, List.of());
    }

    private static Task task(Long vendorCategoryId) {
        Task task = new Task();
        task.setCoupleUserId(COUPLE_ID);
        task.setVendorCategoryId(vendorCategoryId);
        return task;
    }
}

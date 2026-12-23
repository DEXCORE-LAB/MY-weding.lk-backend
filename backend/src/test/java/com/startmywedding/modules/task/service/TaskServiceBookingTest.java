package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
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
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// The status moves only the booking module makes (SMW-133), and the delete message while a request is open
@ExtendWith(MockitoExtension.class)
class TaskServiceBookingTest {

    private static final long COUPLE_ID = 7L;
    private static final long TASK_ID = 12L;
    private static final long PACKAGE_ID = 40L;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private BudgetCategoryRepository budgetCategoryRepository;

    @Mock
    private VendorQueryService vendorQueryService;

    @Mock
    private TaskPackageValidator packageValidator;

    @InjectMocks
    private TaskService service;

    private Task task;

    // A task with the package already selected, as after selectPackageForBooking
    @BeforeEach
    void setUp() {
        task = new Task();
        task.setId(TASK_ID);
        task.setCoupleUserId(COUPLE_ID);
        task.setTitle("Book a photographer");
        task.setSelectedVendorPackageId(PACKAGE_ID);
        task.setSelectedPrice(new BigDecimal("150000.00"));
    }

    // ---- markAwaitingVendor ----

    @Test
    void requestMovesNoVendorToAwaitingVendor() {
        found();

        service.markAwaitingVendor(COUPLE_ID, TASK_ID, PACKAGE_ID);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.AWAITING_VENDOR);
        assertThat(task.getSelectedVendorPackageId()).isEqualTo(PACKAGE_ID);
    }

    @Test
    void newWeddingDateMovesAwaitingPaymentBackToAwaitingVendor() {
        task.setStatus(TaskStatus.AWAITING_PAYMENT);
        found();

        service.markAwaitingVendor(COUPLE_ID, TASK_ID, PACKAGE_ID);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.AWAITING_VENDOR);
    }

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = { "NO_VENDOR", "AWAITING_PAYMENT" },
            mode = EnumSource.Mode.EXCLUDE)
    void awaitingVendorIsRefusedFromOtherStatuses(TaskStatus status) {
        task.setStatus(status);
        found();

        assertThatThrownBy(() -> service.markAwaitingVendor(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getStatus()).isEqualTo(status);
    }

    @Test
    void awaitingVendorIsRefusedForAnotherPackage() {
        found();

        assertThatThrownBy(() -> service.markAwaitingVendor(COUPLE_ID, TASK_ID, 41L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Task 12")
                .hasMessageContaining("package 41");
        assertThat(task.getStatus()).isEqualTo(TaskStatus.NO_VENDOR);
    }

    @Test
    void awaitingVendorIsRefusedWithoutAPackage() {
        task.setSelectedVendorPackageId(null);
        found();

        assertThatThrownBy(() -> service.markAwaitingVendor(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.NO_VENDOR);
    }

    @Test
    void anotherCouplesTaskIs404() {
        when(taskRepository.findByIdAndCoupleUserId(TASK_ID, COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markAwaitingVendor(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Task not found");
        assertThatThrownBy(() -> service.markAwaitingPayment(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.releasePackage(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- markAwaitingPayment ----

    @Test
    void acceptMovesAwaitingVendorToAwaitingPayment() {
        task.setStatus(TaskStatus.AWAITING_VENDOR);
        found();

        service.markAwaitingPayment(COUPLE_ID, TASK_ID, PACKAGE_ID);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.AWAITING_PAYMENT);
        assertThat(task.getSelectedPrice()).isEqualByComparingTo("150000.00");
    }

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = "AWAITING_VENDOR", mode = EnumSource.Mode.EXCLUDE)
    void awaitingPaymentIsRefusedFromOtherStatuses(TaskStatus status) {
        task.setStatus(status);
        found();

        assertThatThrownBy(() -> service.markAwaitingPayment(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getStatus()).isEqualTo(status);
    }

    // ---- releasePackage ----

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = { "AWAITING_VENDOR", "AWAITING_PAYMENT" })
    void releaseGoesBackToNoVendorWithoutThePackage(TaskStatus status) {
        task.setStatus(status);
        found();

        service.releasePackage(COUPLE_ID, TASK_ID, PACKAGE_ID);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.NO_VENDOR);
        assertThat(task.getSelectedVendorPackageId()).isNull();
        assertThat(task.getSelectedPrice()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = { "AWAITING_VENDOR", "AWAITING_PAYMENT" },
            mode = EnumSource.Mode.EXCLUDE)
    void releaseIsRefusedFromOtherStatuses(TaskStatus status) {
        task.setStatus(status);
        found();

        assertThatThrownBy(() -> service.releasePackage(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getStatus()).isEqualTo(status);
        assertThat(task.getSelectedVendorPackageId()).isEqualTo(PACKAGE_ID);
    }

    @Test
    void releaseIsRefusedForAnotherPackage() {
        task.setStatus(TaskStatus.AWAITING_VENDOR);
        found();

        assertThatThrownBy(() -> service.releasePackage(COUPLE_ID, TASK_ID, 41L))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getSelectedVendorPackageId()).isEqualTo(PACKAGE_ID);
    }

    // ---- delete while a request is open (LP: keep 400 and the code, clearer message) ----

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = { "AWAITING_VENDOR", "AWAITING_PAYMENT" })
    void deleteWithOpenRequestSaysCancelItFirst(TaskStatus status) {
        task.setStatus(status);
        found();

        assertThatThrownBy(() -> service.delete(COUPLE_ID, TASK_ID))
                .isInstanceOfSatisfying(BadRequestException.class, e -> {
                    assertThat(e.getMessage()).isEqualTo("Cancel the booking request first.");
                    assertThat(e.getCode()).isEqualTo(TaskErrorCodes.TASK_DELETE_NOT_ALLOWED);
                });
        verify(taskRepository, never()).delete(task);
    }

    @Test
    void deleteOfConfirmedTaskKeepsTheOldMessage() {
        task.setStatus(TaskStatus.CONFIRMED);
        found();

        assertThatThrownBy(() -> service.delete(COUPLE_ID, TASK_ID))
                .isInstanceOfSatisfying(BadRequestException.class, e -> {
                    assertThat(e.getMessage()).isEqualTo(TaskErrorCodes.DELETE_NOT_ALLOWED_MESSAGE);
                    assertThat(e.getCode()).isEqualTo(TaskErrorCodes.TASK_DELETE_NOT_ALLOWED);
                });
        verify(taskRepository, never()).delete(task);
    }

    private void found() {
        when(taskRepository.findByIdAndCoupleUserId(TASK_ID, COUPLE_ID)).thenReturn(Optional.of(task));
    }
}

package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.vendor.service.PackageForTask;
import com.startmywedding.modules.vendor.service.VendorQueryService;

// What selectPackageForBooking saves; the rules themselves are in TaskPackageValidatorTest
@ExtendWith(MockitoExtension.class)
class TaskServiceSelectPackageTest {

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

    // Already has an older package, so a re-select can be checked too
    @BeforeEach
    void setUp() {
        task = new Task();
        task.setId(TASK_ID);
        task.setCoupleUserId(COUPLE_ID);
        task.setTitle("Book a photographer");
        task.setSelectedVendorPackageId(39L);
        task.setSelectedPrice(new BigDecimal("90000.00"));
    }

    @Test
    void savesThePackageAndLookupPriceButNotTheStatus() {
        when(taskRepository.findByIdAndCoupleUserId(TASK_ID, COUPLE_ID)).thenReturn(Optional.of(task));
        when(packageValidator.check(task, COUPLE_ID, PACKAGE_ID)).thenReturn(new PackageForTask(PACKAGE_ID, 3L,
                "Lanka Studio", "PHOTOGRAPHER", "Gold Album", new BigDecimal("150000.00"), true, false, true));

        TaskResponse response = service.selectPackageForBooking(COUPLE_ID, TASK_ID, PACKAGE_ID);

        assertThat(task.getSelectedVendorPackageId()).isEqualTo(PACKAGE_ID);
        assertThat(task.getSelectedPrice()).isEqualByComparingTo("150000.00");
        assertThat(task.getStatus()).isEqualTo(TaskStatus.NO_VENDOR);
        assertThat(response.selectedVendorPackageId()).isEqualTo(PACKAGE_ID);
        assertThat(response.selectedPrice()).isEqualByComparingTo("150000.00");
    }

    @Test
    void anotherCouplesTaskIs404BeforeAnyPackageCheck() {
        when(taskRepository.findByIdAndCoupleUserId(TASK_ID, COUPLE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.selectPackageForBooking(COUPLE_ID, TASK_ID, PACKAGE_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Task not found");
        verifyNoInteractions(packageValidator);
    }

    @Test
    void refusedPackageKeepsTheOldOne() {
        when(taskRepository.findByIdAndCoupleUserId(TASK_ID, COUPLE_ID)).thenReturn(Optional.of(task));
        BadRequestException refused = new BadRequestException(TaskErrorCodes.PACKAGE_NOT_AVAILABLE_MESSAGE,
                TaskErrorCodes.PACKAGE_NOT_AVAILABLE);
        when(packageValidator.check(task, COUPLE_ID, PACKAGE_ID)).thenThrow(refused);

        assertThatThrownBy(() -> service.selectPackageForBooking(COUPLE_ID, TASK_ID, PACKAGE_ID)).isSameAs(refused);

        assertThat(task.getSelectedVendorPackageId()).isEqualTo(39L);
        assertThat(task.getSelectedPrice()).isEqualByComparingTo("90000.00");
    }
}

package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.task.entity.TaskStatus;

// Every from/to pair, with and without a package, against the table in task-model.md section 3
class TaskStatusRulesTest {

    // The 9 couple moves of the doc
    private static final Set<String> ALLOWED_WITHOUT_PACKAGE = Set.of(
            "NO_VENDOR>EXTERNAL_VENDOR", "NO_VENDOR>COMPLETED",
            "EXTERNAL_VENDOR>EXTERNAL_VENDOR", "EXTERNAL_VENDOR>NO_VENDOR", "EXTERNAL_VENDOR>COMPLETED",
            "CONFIRMED>COMPLETED",
            "COMPLETED>NO_VENDOR", "COMPLETED>EXTERNAL_VENDOR",
            "CANCELLED>NO_VENDOR");

    // With a package: only the confirmed booking can be completed, and a cancelled one let go
    private static final Set<String> ALLOWED_WITH_PACKAGE = Set.of("CONFIRMED>COMPLETED", "CANCELLED>NO_VENDOR");

    static Stream<Arguments> everyPair() {
        return Stream.of(TaskStatus.values())
                .flatMap(from -> Stream.of(TaskStatus.values()).map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("everyPair")
    void withoutPackage(TaskStatus from, TaskStatus to) {
        expect(from, to, false, ALLOWED_WITHOUT_PACKAGE.contains(from + ">" + to));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("everyPair")
    void withPackage(TaskStatus from, TaskStatus to) {
        expect(from, to, true, ALLOWED_WITH_PACKAGE.contains(from + ">" + to));
    }

    @ParameterizedTest
    @EnumSource(value = TaskStatus.class, names = { "AWAITING_VENDOR", "AWAITING_PAYMENT", "CONFIRMED", "CANCELLED" })
    void bookingStatusesAreNeverATarget(TaskStatus to) {
        for (TaskStatus from : TaskStatus.values()) {
            BadRequestException e = catchThrowableOfType(BadRequestException.class,
                    () -> TaskStatusRules.checkCoupleMove(from, to, false));
            assertThat(e.getMessage()).isEqualTo("This status is set by the booking flow");
        }
    }

    private static void expect(TaskStatus from, TaskStatus to, boolean hasPackage, boolean allowed) {
        if (allowed) {
            assertThatCode(() -> TaskStatusRules.checkCoupleMove(from, to, hasPackage)).doesNotThrowAnyException();
        } else {
            BadRequestException e = catchThrowableOfType(BadRequestException.class,
                    () -> TaskStatusRules.checkCoupleMove(from, to, hasPackage));
            assertThat(e).as("%s -> %s should be refused", from, to).isNotNull();
            assertThat(e.getCode()).isEqualTo(TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED);
        }
    }
}

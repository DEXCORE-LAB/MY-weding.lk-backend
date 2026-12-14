package com.startmywedding.modules.task.service;

import static com.startmywedding.modules.task.entity.TaskStatus.CANCELLED;
import static com.startmywedding.modules.task.entity.TaskStatus.COMPLETED;
import static com.startmywedding.modules.task.entity.TaskStatus.CONFIRMED;
import static com.startmywedding.modules.task.entity.TaskStatus.EXTERNAL_VENDOR;
import static com.startmywedding.modules.task.entity.TaskStatus.NO_VENDOR;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.task.entity.TaskStatus;

/**
 * The moves a couple may make, from the "couple moves" table in docs/design/task-model.md section 3.
 * Anything not listed here is refused. Booking and payment moves get their own rules later.
 */
public final class TaskStatusRules {

    // Set only by booking and payment, never by the couple
    static final Set<TaskStatus> BOOKING_STATUSES = EnumSet.of(TaskStatus.AWAITING_VENDOR,
            TaskStatus.AWAITING_PAYMENT, CONFIRMED, CANCELLED);

    static final Map<TaskStatus, Set<TaskStatus>> COUPLE_MOVES = Map.of(
            NO_VENDOR, EnumSet.of(EXTERNAL_VENDOR, COMPLETED),
            // EXTERNAL_VENDOR -> EXTERNAL_VENDOR is the edit of the outside vendor's details
            EXTERNAL_VENDOR, EnumSet.of(EXTERNAL_VENDOR, NO_VENDOR, COMPLETED),
            CONFIRMED, EnumSet.of(COMPLETED),
            // Undo, only without a package (checked below)
            COMPLETED, EnumSet.of(NO_VENDOR, EXTERNAL_VENDOR),
            CANCELLED, EnumSet.of(NO_VENDOR));

    private TaskStatusRules() {
    }

    /**
     * Throws if the couple may not move a task from one status to another.
     * hasPackage: a package is set at all; an active package is one that isn't CANCELLED.
     */
    public static void checkCoupleMove(TaskStatus from, TaskStatus to, boolean hasPackage) {
        if (BOOKING_STATUSES.contains(to)) {
            throw refused("This status is set by the booking flow");
        }
        if (!COUPLE_MOVES.getOrDefault(from, Set.of()).contains(to)) {
            throw refused("Can't change the status from " + from + " to " + to);
        }
        boolean activePackage = hasPackage && from != CANCELLED;
        // With an active package the couple may only mark a confirmed booking as done
        if (activePackage && from != CONFIRMED) {
            throw refused("This task has a vendor package");
        }
    }

    private static BadRequestException refused(String message) {
        return new BadRequestException(message, TaskErrorCodes.TASK_STATUS_CHANGE_NOT_ALLOWED);
    }
}

package com.startmywedding.modules.task.entity;

/**
 * Where a task stands. Allowed moves are in docs/design/task-model.md (built in Sprint 2).
 * Payment status is separate and belongs to the payment module.
 */
public enum TaskStatus {
    NO_VENDOR,
    AWAITING_VENDOR,
    AWAITING_PAYMENT,
    CONFIRMED,
    COMPLETED,
    CANCELLED,
    EXTERNAL_VENDOR
}

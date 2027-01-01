package com.startmywedding.modules.task.service;

// Machine-readable ErrorResponse.code values for couple tasks and budget (SMW-107)
public final class TaskErrorCodes {

    // The task has an active package (set and not CANCELLED)
    public static final String TASK_DELETE_NOT_ALLOWED = "TASK_DELETE_NOT_ALLOWED";
    public static final String DELETE_NOT_ALLOWED_MESSAGE = "This task has a vendor package and can't be deleted";
    // Same code, clearer message while a booking request is open (LP, SMW-133)
    public static final String CANCEL_BOOKING_FIRST_MESSAGE = "Cancel the booking request first.";

    // Changing the vendor category of a task with an active package, or of a default task (SMW-143)
    public static final String TASK_CATEGORY_LOCKED = "TASK_CATEGORY_LOCKED";
    public static final String CATEGORY_LOCKED_MESSAGE =
            "The vendor category can't change while the task has a vendor package";
    public static final String DEFAULT_CATEGORY_LOCKED_MESSAGE =
            "The vendor category of a default task can't change. To change this, delete the task and add your own.";

    // Not in the active vendor categories
    public static final String UNKNOWN_VENDOR_CATEGORY = "UNKNOWN_VENDOR_CATEGORY";
    public static final String UNKNOWN_VENDOR_CATEGORY_MESSAGE = "Unknown vendor category";

    // A status move that isn't in the couple's table (message says why)
    public static final String TASK_STATUS_CHANGE_NOT_ALLOWED = "TASK_STATUS_CHANGE_NOT_ALLOWED";

    // Moving to EXTERNAL_VENDOR without a name
    public static final String EXTERNAL_VENDOR_NAME_REQUIRED = "EXTERNAL_VENDOR_NAME_REQUIRED";
    public static final String NAME_REQUIRED_MESSAGE = "Enter the outside vendor's name";

    // External fields sent with a status other than EXTERNAL_VENDOR
    public static final String EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED = "EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED";
    public static final String FIELDS_NOT_ALLOWED_MESSAGE = "External vendor details are only for EXTERNAL_VENDOR";

    // Selecting a package on a task that isn't NO_VENDOR
    public static final String TASK_PACKAGE_CHANGE_NOT_ALLOWED = "TASK_PACKAGE_CHANGE_NOT_ALLOWED";
    public static final String PACKAGE_CHANGE_NOT_ALLOWED_MESSAGE = "The package can't be changed at this stage";

    // Unpublished, deleted, or the vendor isn't approved (the message doesn't say which)
    public static final String PACKAGE_NOT_AVAILABLE = "PACKAGE_NOT_AVAILABLE";
    public static final String PACKAGE_NOT_AVAILABLE_MESSAGE = "This package isn't available";

    // The task needs another kind of vendor, or has no vendor category at all
    public static final String PACKAGE_CATEGORY_MISMATCH = "PACKAGE_CATEGORY_MISMATCH";
    public static final String CATEGORY_MISMATCH_MESSAGE = "This package is for a different vendor category";
    public static final String TASK_WITHOUT_CATEGORY_MESSAGE = "Choose a vendor category for this task first";

    // Same name as another of the couple's categories (ignoring case and outer spaces), 409
    public static final String BUDGET_CATEGORY_NAME_TAKEN = "BUDGET_CATEGORY_NAME_TAKEN";
    public static final String NAME_TAKEN_MESSAGE = "You already have a budget category with this name";

    // Deleting a category that still has expenses
    public static final String CATEGORY_HAS_EXPENSES = "CATEGORY_HAS_EXPENSES";
    public static final String HAS_EXPENSES_MESSAGE = "This category has expenses. Move or delete them first.";

    public static final String TASK_NOT_FOUND = "Task not found";
    public static final String PACKAGE_NOT_FOUND = "Package not found";
    public static final String BUDGET_CATEGORY_NOT_FOUND = "Budget category not found";
    public static final String EXPENSE_NOT_FOUND = "Expense not found";

    private TaskErrorCodes() {
    }
}

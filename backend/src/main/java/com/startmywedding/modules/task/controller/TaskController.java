package com.startmywedding.modules.task.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.common.config.OpenApiConfig;
import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.security.AuthenticatedUser;
import com.startmywedding.modules.task.dto.request.TaskRequest;
import com.startmywedding.modules.task.dto.request.TaskStatusRequest;
import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.service.PlanningSetupService;
import com.startmywedding.modules.task.service.TaskService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * The couple's planning tasks (SMW-107). COUPLE only: SecurityConfig guards /api/v1/couple/**.
 * Every method creates the defaults first, outside any transaction (ensureDefaults refuses to run inside one).
 */
@Tag(name = "Couple: tasks", description = "The couple's planning tasks (COUPLE only)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(responseCode = "401", description = "Not logged in",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@ApiResponse(responseCode = "403", description = "Not a couple",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
@RestController
@RequestMapping("/api/v1/couple/tasks")
public class TaskController {

    private final PlanningSetupService planningSetupService;
    private final TaskService taskService;

    public TaskController(PlanningSetupService planningSetupService, TaskService taskService) {
        this.planningSetupService = planningSetupService;
        this.taskService = taskService;
    }

    @Operation(summary = "The couple's tasks, by display order then id",
            description = "The first call creates the 25 default tasks and 13 budget categories.")
    @ApiResponse(responseCode = "200", description = "All tasks, or only those with the given status")
    @ApiResponse(responseCode = "400", description = "Unknown status",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public List<TaskResponse> list(
            @Parameter(description = "Only tasks with this status; leave it out for all")
            @RequestParam(name = "status", required = false) TaskStatus status,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return taskService.list(user.id(), status);
    }

    @Operation(summary = "One of the couple's tasks")
    @ApiResponse(responseCode = "200", description = "The task")
    @ApiResponse(responseCode = "404", description = "No such task for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public TaskResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return taskService.get(user.id(), id);
    }

    @Operation(summary = "Add a task", description = "Starts as NO_VENDOR. Without displayOrder it goes to the end.")
    @ApiResponse(responseCode = "201", description = "Task created")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code UNKNOWN_VENDOR_CATEGORY",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Budget category not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(@Valid @RequestBody TaskRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return taskService.create(user.id(), request);
    }

    @Operation(summary = "Edit a task",
            description = "Replaces title, categories, estimated cost and due date (a field left out is cleared). "
                    + "displayOrder left out keeps its place. Status, package, price and external vendor never change here. "
                    + "The vendor category can't change on a default task or while the task has an active package, "
                    + "so always send the saved one (leaving it out is a change too).")
    @ApiResponse(responseCode = "200", description = "Task updated")
    @ApiResponse(responseCode = "400",
            description = "fieldErrors, or code UNKNOWN_VENDOR_CATEGORY or TASK_CATEGORY_LOCKED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Task or budget category not found for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PutMapping("/{id}")
    public TaskResponse update(@PathVariable("id") Long id, @Valid @RequestBody TaskRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return taskService.update(user.id(), id, request);
    }

    @Operation(summary = "Change a task's status",
            description = "Couple moves only: NO_VENDOR -> EXTERNAL_VENDOR or COMPLETED; EXTERNAL_VENDOR -> "
                    + "EXTERNAL_VENDOR (edit), NO_VENDOR or COMPLETED; CONFIRMED -> COMPLETED; COMPLETED -> "
                    + "NO_VENDOR or EXTERNAL_VENDOR (only without a package); CANCELLED -> NO_VENDOR (clears the "
                    + "package and price). External vendor fields only with EXTERNAL_VENDOR, name required.")
    @ApiResponse(responseCode = "200", description = "Status changed")
    @ApiResponse(responseCode = "400", description = "fieldErrors, or code TASK_STATUS_CHANGE_NOT_ALLOWED, "
            + "EXTERNAL_VENDOR_NAME_REQUIRED or EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such task for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PatchMapping("/{id}/status")
    public TaskResponse changeStatus(@PathVariable("id") Long id, @Valid @RequestBody TaskStatusRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        return taskService.changeStatus(user.id(), id, request);
    }

    @Operation(summary = "Delete a task", description = "Default tasks too. Not while it has an active vendor package.")
    @ApiResponse(responseCode = "204", description = "Task deleted")
    @ApiResponse(responseCode = "400", description = "code TASK_DELETE_NOT_ALLOWED",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "No such task for this couple",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, @AuthenticationPrincipal AuthenticatedUser user) {
        planningSetupService.ensureDefaults(user.id());
        taskService.delete(user.id(), id);
    }
}

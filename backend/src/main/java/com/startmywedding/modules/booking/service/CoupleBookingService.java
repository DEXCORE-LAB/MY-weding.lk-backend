package com.startmywedding.modules.booking.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.booking.dto.response.BookingResponse;
import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.mapper.BookingMapper;
import com.startmywedding.modules.booking.repository.BookingRepository;
import com.startmywedding.modules.task.service.TaskErrorCodes;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.vendor.service.PackageForBooking;
import com.startmywedding.modules.vendor.service.PackageLookup;

/**
 * The couple's side of bookings (SMW-133): send a request from a task, cancel it, read them.
 * Every method takes the logged-in couple's id, so another couple's booking is simply "not found".
 */
@Service
@Transactional
public class CoupleBookingService {

    private static final Logger log = LoggerFactory.getLogger(CoupleBookingService.class);

    // Names of the unique keys in V202612231300__booking_create_table.sql
    private static final String ACTIVE_TASK_KEY = "uk_booking_active_task";
    private static final String ACTIVE_PACKAGE_KEY = "uk_booking_active_package";

    private final BookingRepository bookingRepository;
    private final TaskService taskService;
    private final WeddingDetailsService weddingDetailsService;
    private final PackageLookup packageLookup;
    private final Clock clock;

    @Autowired
    public CoupleBookingService(BookingRepository bookingRepository, TaskService taskService,
            WeddingDetailsService weddingDetailsService, PackageLookup packageLookup) {
        this(bookingRepository, taskService, weddingDetailsService, packageLookup,
                Clock.system(WeddingDetailsService.SRI_LANKA));
    }

    // Tests pass a fixed clock
    CoupleBookingService(BookingRepository bookingRepository, TaskService taskService,
            WeddingDetailsService weddingDetailsService, PackageLookup packageLookup, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.taskService = taskService;
        this.weddingDetailsService = weddingDetailsService;
        this.packageLookup = packageLookup;
        this.clock = clock;
    }

    /**
     * Sends a request for a package from one of the couple's tasks. Everything happens in one transaction:
     * if any check or write fails, no booking is saved and the task is unchanged.
     */
    public BookingResponse request(Long coupleUserId, Long taskId, Long packageId) {
        // 1) The task is the couple's own (404)
        taskService.get(coupleUserId, taskId);

        // 2) A wedding date, today or later in Sri Lanka. The row stays locked until we commit,
        // so a date change waits and then moves this booking too
        LocalDate weddingDate = weddingDetailsService.findWeddingDateForUpdate(coupleUserId)
                .orElseThrow(() -> new BadRequestException(BookingErrorCodes.DATE_REQUIRED_MESSAGE,
                        BookingErrorCodes.WEDDING_DATE_REQUIRED));
        if (weddingDate.isBefore(today())) {
            throw new BadRequestException(BookingErrorCodes.DATE_PASSED_MESSAGE, BookingErrorCodes.WEDDING_DATE_PASSED);
        }

        // 3) Navodya's package rules, and the package and its price saved on the task
        taskService.selectPackageForBooking(coupleUserId, taskId, packageId);

        // 4) Not the same package on another active booking (the unique key covers two at once)
        if (bookingRepository.existsActiveForPackage(coupleUserId, packageId)) {
            throw packageAlreadyRequested();
        }

        // Step 3 already refused a hidden package, so it must be there
        PackageForBooking pkg = packageLookup.findForBooking(packageId, coupleUserId)
                .orElseThrow(() -> new IllegalStateException("Package " + packageId + " vanished during a request"));

        Booking booking = new Booking();
        booking.setCoupleUserId(coupleUserId);
        booking.setTaskId(taskId);
        booking.setPackageId(pkg.id());
        booking.setVendorId(pkg.vendorId());
        booking.setPackageName(pkg.name());
        booking.setPackageDescription(pkg.description());
        booking.setPrice(pkg.price());
        booking.setBookingFeePercent(pkg.advancePercent());
        booking.setBookingFee(bookingFee(pkg.price(), pkg.advancePercent()));
        booking.setVendorBusinessName(pkg.vendorBusinessName());
        booking.setCategoryCode(pkg.vendorCategoryCode());
        booking.setWeddingDate(weddingDate);

        Booking saved = saveNew(booking);
        taskService.markAwaitingVendor(coupleUserId, taskId, packageId);

        log.info("Couple {} requested booking {} for task {} and package {}", coupleUserId, saved.getId(), taskId,
                packageId);
        return BookingMapper.toResponse(saved);
    }

    /**
     * Free cancel by the couple before payment: PENDING or ACCEPTED only. The task goes back to NO_VENDOR.
     */
    public BookingResponse cancel(Long coupleUserId, Long bookingId) {
        // Locked, so a vendor acting at the same moment waits and then sees the new status
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getCoupleUserId().equals(coupleUserId))
                .orElseThrow(() -> new ResourceNotFoundException(BookingErrorCodes.BOOKING_NOT_FOUND));

        BookingStatus from = booking.getStatus();
        if (from != BookingStatus.PENDING && from != BookingStatus.ACCEPTED) {
            throw new DuplicateResourceException(BookingErrorCodes.CANCEL_NOT_ALLOWED_MESSAGE,
                    BookingErrorCodes.BOOKING_STATUS_CHANGE_NOT_ALLOWED);
        }

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledBy(BookingParty.COUPLE);
        booking.setCancelledAt(Instant.now(clock));
        // A deleted task has nothing to release
        if (booking.getTaskId() != null) {
            taskService.releasePackage(coupleUserId, booking.getTaskId(), booking.getPackageId());
        }
        // So the response has the new updatedAt
        bookingRepository.flush();

        log.info("Couple {} cancelled booking {} (was {})", coupleUserId, bookingId, from);
        return BookingMapper.toResponse(booking);
    }

    // Newest first; the frontend matches them to tasks by taskId
    @Transactional(readOnly = true)
    public List<BookingResponse> list(Long coupleUserId) {
        return bookingRepository.findByCoupleUserIdOrderByCreatedAtDescIdDesc(coupleUserId).stream()
                .map(BookingMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public BookingResponse get(Long coupleUserId, Long bookingId) {
        return bookingRepository.findByIdAndCoupleUserId(bookingId, coupleUserId)
                .map(BookingMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(BookingErrorCodes.BOOKING_NOT_FOUND));
    }

    // price x percent / 100, rounded to 2 decimals (half up)
    static BigDecimal bookingFee(BigDecimal price, int percent) {
        return price.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    // Two requests at the same moment: the second one waits on the unique key, then gets a clear answer
    private Booking saveNew(Booking booking) {
        try {
            return bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(ACTIVE_TASK_KEY)) {
                // Same answer as when the task already has a request
                throw new BadRequestException(TaskErrorCodes.PACKAGE_CHANGE_NOT_ALLOWED_MESSAGE,
                        TaskErrorCodes.TASK_PACKAGE_CHANGE_NOT_ALLOWED);
            }
            if (cause.contains(ACTIVE_PACKAGE_KEY)) {
                throw packageAlreadyRequested();
            }
            throw e;
        }
    }

    private static DuplicateResourceException packageAlreadyRequested() {
        return new DuplicateResourceException(BookingErrorCodes.PACKAGE_ALREADY_ON_TASK_MESSAGE,
                BookingErrorCodes.PACKAGE_ALREADY_ON_TASK);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(WeddingDetailsService.SRI_LANKA));
    }
}

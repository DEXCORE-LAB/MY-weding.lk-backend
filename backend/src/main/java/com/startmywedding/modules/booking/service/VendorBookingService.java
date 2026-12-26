package com.startmywedding.modules.booking.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.booking.dto.response.BookingCoupleResponse;
import com.startmywedding.modules.booking.dto.response.VendorBookingResponse;
import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.booking.entity.BookingParty;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.mapper.BookingMapper;
import com.startmywedding.modules.booking.repository.BookingRepository;
import com.startmywedding.modules.task.service.TaskService;
import com.startmywedding.modules.task.service.WeddingDetailsService;
import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.user.service.UserService;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * The vendor's side of bookings (SMW-133): list, accept, reject, cancel.
 * Every method takes the logged-in vendor's USER id; a vendor that isn't APPROVED gets 403 VENDOR_NOT_APPROVED,
 * and another vendor's booking is simply "not found".
 */
@Service
@Transactional
public class VendorBookingService {

    private static final Logger log = LoggerFactory.getLogger(VendorBookingService.class);

    private static final Set<BookingStatus> CANCELLABLE = EnumSet.of(BookingStatus.PENDING, BookingStatus.ACCEPTED);

    private final BookingRepository bookingRepository;
    private final TaskService taskService;
    private final VendorQueryService vendorQueryService;
    private final UserService userService;
    private final Clock clock;

    @Autowired
    public VendorBookingService(BookingRepository bookingRepository, TaskService taskService,
            VendorQueryService vendorQueryService, UserService userService) {
        this(bookingRepository, taskService, vendorQueryService, userService,
                Clock.system(WeddingDetailsService.SRI_LANKA));
    }

    // Tests pass a fixed clock
    VendorBookingService(BookingRepository bookingRepository, TaskService taskService,
            VendorQueryService vendorQueryService, UserService userService, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.taskService = taskService;
        this.vendorQueryService = vendorQueryService;
        this.userService = userService;
        this.clock = clock;
    }

    // Newest first; no statuses = all of them. Page and size are checked by the controller.
    @Transactional(readOnly = true)
    public PageResponse<VendorBookingResponse> list(Long vendorUserId, Collection<BookingStatus> statuses, int page,
            int size) {
        Long vendorId = vendorQueryService.getApprovedVendorId(vendorUserId);
        PageRequest pageable = PageRequest.of(page, size);
        Page<Booking> found = statuses == null || statuses.isEmpty()
                ? bookingRepository.findForVendor(vendorId, pageable)
                : bookingRepository.findForVendorByStatuses(vendorId, statuses, pageable);
        return PageResponse.from(found.map(this::toResponse));
    }

    // SMW-134: couples who sent this vendor a request (any status), once each, with their latest wedding date
    @Transactional(readOnly = true)
    public List<BookingCoupleResponse> listCouples(Long vendorUserId) {
        Long vendorId = vendorQueryService.getApprovedVendorId(vendorUserId);
        List<Booking> latest = bookingRepository.findLatestPerCoupleForVendor(vendorId);
        // One query for all couples' names
        Map<Long, CoupleNames> names = userService.findCoupleNamesByIds(latest.stream()
                .map(Booking::getCoupleUserId)
                .toList());
        return latest.stream()
                .map(booking -> new BookingCoupleResponse(booking.getCoupleUserId(),
                        names.get(booking.getCoupleUserId()), booking.getWeddingDate()))
                .toList();
    }

    @Transactional(readOnly = true)
    public VendorBookingResponse get(Long vendorUserId, Long bookingId) {
        Long vendorId = vendorQueryService.getApprovedVendorId(vendorUserId);
        return bookingRepository.findByIdAndVendorId(bookingId, vendorId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(BookingErrorCodes.BOOKING_NOT_FOUND));
    }

    /**
     * PENDING to ACCEPTED. It doesn't block the vendor's date: only payment confirms (Sprint 4).
     * Refused once the wedding date has passed (LP).
     */
    public VendorBookingResponse accept(Long vendorUserId, Long bookingId) {
        Booking booking = lockOwn(vendorUserId, bookingId);
        requirePending(booking);
        if (booking.getWeddingDate().isBefore(today())) {
            throw new BadRequestException(BookingErrorCodes.VENDOR_DATE_PASSED_MESSAGE,
                    BookingErrorCodes.WEDDING_DATE_PASSED);
        }

        booking.setStatus(BookingStatus.ACCEPTED);
        booking.setRespondedAt(Instant.now(clock));
        if (booking.getTaskId() != null) {
            taskService.markAwaitingPayment(booking.getCoupleUserId(), booking.getTaskId(), booking.getPackageId());
        }
        return finish(booking, "accepted", BookingStatus.PENDING);
    }

    // PENDING to REJECTED; the couple's task is free again
    public VendorBookingResponse reject(Long vendorUserId, Long bookingId) {
        Booking booking = lockOwn(vendorUserId, bookingId);
        requirePending(booking);

        booking.setStatus(BookingStatus.REJECTED);
        booking.setRespondedAt(Instant.now(clock));
        releaseTask(booking);
        return finish(booking, "rejected", BookingStatus.PENDING);
    }

    // Free cancel before payment: PENDING or ACCEPTED. A CONFIRMED booking needs a support ticket (later).
    public VendorBookingResponse cancel(Long vendorUserId, Long bookingId) {
        Booking booking = lockOwn(vendorUserId, bookingId);
        BookingStatus from = booking.getStatus();
        if (!CANCELLABLE.contains(from)) {
            throw new DuplicateResourceException(BookingErrorCodes.CANCEL_NOT_ALLOWED_MESSAGE,
                    BookingErrorCodes.BOOKING_STATUS_CHANGE_NOT_ALLOWED);
        }

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledBy(BookingParty.VENDOR);
        booking.setCancelledAt(Instant.now(clock));
        releaseTask(booking);
        return finish(booking, "cancelled", from);
    }

    // 403 first, then the locked row; another vendor's booking is 404
    private Booking lockOwn(Long vendorUserId, Long bookingId) {
        Long vendorId = vendorQueryService.getApprovedVendorId(vendorUserId);
        return bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getVendorId().equals(vendorId))
                .orElseThrow(() -> new ResourceNotFoundException(BookingErrorCodes.BOOKING_NOT_FOUND));
    }

    private static void requirePending(Booking booking) {
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new DuplicateResourceException(BookingErrorCodes.RESPOND_NOT_ALLOWED_MESSAGE,
                    BookingErrorCodes.BOOKING_STATUS_CHANGE_NOT_ALLOWED);
        }
    }

    // A deleted task has nothing to release
    private void releaseTask(Booking booking) {
        if (booking.getTaskId() != null) {
            taskService.releasePackage(booking.getCoupleUserId(), booking.getTaskId(), booking.getPackageId());
        }
    }

    private VendorBookingResponse finish(Booking booking, String action, BookingStatus from) {
        // So the response has the new updatedAt
        bookingRepository.flush();
        log.info("Vendor {} {} booking {} (was {})", booking.getVendorId(), action, booking.getId(), from);
        return toResponse(booking);
    }

    private VendorBookingResponse toResponse(Booking booking) {
        return BookingMapper.toVendorResponse(booking,
                userService.findCoupleNames(booking.getCoupleUserId()).orElse(null));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(WeddingDetailsService.SRI_LANKA));
    }
}

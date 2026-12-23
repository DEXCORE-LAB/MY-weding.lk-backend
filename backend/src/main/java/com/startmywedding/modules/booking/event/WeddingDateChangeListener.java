package com.startmywedding.modules.booking.event;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.booking.entity.BookingStatus;
import com.startmywedding.modules.booking.repository.BookingRepository;
import com.startmywedding.modules.booking.service.BookingErrorCodes;
import com.startmywedding.modules.task.event.WeddingDateChangedEvent;
import com.startmywedding.modules.task.service.TaskService;

/**
 * Keeps open bookings in step with the couple's wedding date (SMW-133, LP). Runs inside the wedding
 * details save's transaction, so throwing here means the new date isn't saved either.
 * - New date: PENDING and ACCEPTED bookings get it; ACCEPTED ones go back to PENDING (the vendor decides again).
 * - Date cleared while there are PENDING or ACCEPTED bookings: 409, cancel the requests first.
 * Finished bookings keep the date they had.
 */
@Component
public class WeddingDateChangeListener {

    private static final Logger log = LoggerFactory.getLogger(WeddingDateChangeListener.class);

    private static final List<BookingStatus> OPEN = List.of(BookingStatus.PENDING, BookingStatus.ACCEPTED);

    private final BookingRepository bookingRepository;
    private final TaskService taskService;

    public WeddingDateChangeListener(BookingRepository bookingRepository, TaskService taskService) {
        this.bookingRepository = bookingRepository;
        this.taskService = taskService;
    }

    // MANDATORY: published outside a transaction would mean a half-saved change, so fail loudly instead
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onWeddingDateChanged(WeddingDateChangedEvent event) {
        Long couple = event.coupleUserId();
        // Locked, so a vendor accepting or the couple cancelling at the same moment waits for us
        List<Booking> open = bookingRepository.findByCoupleAndStatusForUpdate(couple, OPEN);
        if (open.isEmpty()) {
            return;
        }
        if (event.newDate() == null) {
            throw new DuplicateResourceException(BookingErrorCodes.OPEN_REQUESTS_MESSAGE,
                    BookingErrorCodes.WEDDING_DATE_HAS_OPEN_REQUESTS);
        }

        int backToPending = 0;
        for (Booking booking : open) {
            booking.setWeddingDate(event.newDate());
            if (booking.getStatus() == BookingStatus.ACCEPTED) {
                booking.setStatus(BookingStatus.PENDING);
                booking.setRespondedAt(null);
                if (booking.getTaskId() != null) {
                    taskService.markAwaitingVendor(couple, booking.getTaskId(), booking.getPackageId());
                }
                backToPending++;
            }
        }
        log.info("Couple {} changed the wedding date: {} open bookings moved, {} back to PENDING", couple,
                open.size(), backToPending);
    }
}

package com.startmywedding.modules.task.event;

import java.time.LocalDate;

/**
 * Published by WeddingDetailsService inside the save's transaction when the wedding date really changes (SMW-133).
 * Listeners run in the same transaction: if one throws, the new date isn't saved.
 * newDate is null when the couple cleared the date; oldDate is null when there was none.
 */
public record WeddingDateChangedEvent(Long coupleUserId, LocalDate oldDate, LocalDate newDate) {
}

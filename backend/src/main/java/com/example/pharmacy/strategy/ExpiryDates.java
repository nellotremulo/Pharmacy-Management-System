package com.example.pharmacy.strategy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Date arithmetic shared by the notification strategies. */
final class ExpiryDates {

    private ExpiryDates() {
    }

    /**
     * Whole days from {@code today} to {@code expiry} (negative if past).
     * Not {@code today.until(expiry).getDays()}: that is only the day
     * component of a Period, e.g. 2027-01-31 -> 2027-03-01 is "1 month 1 day",
     * so getDays() returns 1 instead of 29.
     */
    static long daysUntil(LocalDate today, LocalDate expiry) {
        return ChronoUnit.DAYS.between(today, expiry);
    }
}

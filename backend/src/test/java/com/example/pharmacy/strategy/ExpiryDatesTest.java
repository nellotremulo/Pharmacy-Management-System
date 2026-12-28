package com.example.pharmacy.strategy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExpiryDatesTest {

    /** Dates across month ends, where Period.getDays() gave the wrong count. */
    @ParameterizedTest(name = "{0} -> {1} = {2} days")
    @CsvSource({
            "2027-01-31, 2027-03-01, 29",   // Period P1M1D: getDays() was 1
            "2027-01-31, 2027-02-28, 28",   // Period P28D
            "2027-02-01, 2027-03-01, 28",   // Period P1M:   getDays() was 0
            "2026-12-28, 2027-01-27, 30",
            "2027-03-10, 2027-03-10, 0",
            "2027-03-10, 2027-03-03, -7"})
    void countsWholeDaysEvenAcrossMonths(LocalDate today, LocalDate expiry, long days) {
        assertEquals(days, ExpiryDates.daysUntil(today, expiry));
    }
}

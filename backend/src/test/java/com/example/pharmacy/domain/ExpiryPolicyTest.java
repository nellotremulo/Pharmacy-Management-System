package com.example.pharmacy.domain;

import com.example.pharmacy.entity.ExpiryStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class ExpiryPolicyTest {

    @ParameterizedTest(name = "{0} days -> expired={1} soon={2} near={3} status={4}")
    @CsvSource({
            "-9223372036854775808, true, false, false, EXPIRED",
            "-1, true,  false, false, EXPIRED",
            "0,  false, true,  true,  EXPIRING_SOON",
            "7,  false, true,  true,  EXPIRING_SOON",
            "8,  false, true,  false, EXPIRING_SOON",
            "30, false, true,  false, EXPIRING_SOON",
            "31, false, false, false, ACTIVE",
            "9223372036854775807, false, false, false, ACTIVE"})
    void boundariesOfEveryWindow(long days, boolean expired, boolean soon, boolean near, ExpiryStatus status) {
        assertAll(
                () -> assertEquals(expired, ExpiryPolicy.isExpired(days)),
                () -> assertEquals(soon, ExpiryPolicy.isExpiringSoon(days)),
                () -> assertEquals(near, ExpiryPolicy.isNearExpiry(days)),
                () -> assertEquals(status, ExpiryPolicy.statusFor(days)));
    }

    /** The JML postconditions of statusFor, checked on a range of inputs (what RAC does at runtime). */
    @Test
    void statusIsAPartitionAndNearExpiryImpliesExpiringSoon() {
        for (long d = -40; d <= 40; d++) {
            ExpiryStatus s = ExpiryPolicy.statusFor(d);
            assertEquals(s == ExpiryStatus.EXPIRED, ExpiryPolicy.isExpired(d));
            assertEquals(s == ExpiryStatus.EXPIRING_SOON, ExpiryPolicy.isExpiringSoon(d));
            assertEquals(s == ExpiryStatus.ACTIVE, d > ExpiryPolicy.EXPIRING_SOON_DAYS);
            assertTrue(!ExpiryPolicy.isNearExpiry(d) || ExpiryPolicy.isExpiringSoon(d));
        }
    }
}

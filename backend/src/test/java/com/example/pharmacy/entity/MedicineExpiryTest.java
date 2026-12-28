package com.example.pharmacy.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Boundary-value tests on the expiry windows (expired / 7 days / 30 days). */
class MedicineExpiryTest {

    private static MedicineExpiry expiringIn(int days) {
        return MedicineExpiry.builder().expiryDate(LocalDate.now().plusDays(days)).quantity(1).build();
    }

    @ParameterizedTest(name = "expires in {0} days -> expired={1}, expiringSoon={2}, nearExpiry={3}")
    @CsvSource({
            "-1,  true,  false, false",
            "0,   false, true,  true",   // today: expiring soon and near expiry (ExpiryPolicy)
            "1,   false, true,  true",
            "7,   false, true,  true",
            "8,   false, true,  false",
            "30,  false, true,  false",
            "31,  false, false, false"
    })
    void classifiesExpiryWindowsAtTheirBoundaries(int days, boolean expired, boolean soon, boolean near) {
        MedicineExpiry batch = expiringIn(days);
        assertAll(
                () -> assertEquals(days, batch.getDaysUntilExpiry()),
                () -> assertEquals(expired, batch.isExpired()),
                () -> assertEquals(soon, batch.isExpiringSoon()),
                () -> assertEquals(near, batch.isNearExpiry()));
    }

    @Test
    void onCreateSetsTimestampsAndDefaultStatus() {
        MedicineExpiry batch = expiringIn(10);
        batch.setStatus(null);
        batch.onCreate();
        assertNotNull(batch.getCreatedAt());
        assertNotNull(batch.getUpdatedAt());
        assertEquals(ExpiryStatus.ACTIVE, batch.getStatus());
    }

    @Test
    void onCreateKeepsAnExplicitStatus() {
        MedicineExpiry batch = expiringIn(10);
        batch.setStatus(ExpiryStatus.DISPOSED);
        batch.onCreate();
        assertEquals(ExpiryStatus.DISPOSED, batch.getStatus());
    }

    @Test
    void builderDefaultsStatusToActive() {
        assertEquals(ExpiryStatus.ACTIVE, expiringIn(3).getStatus());
    }
}

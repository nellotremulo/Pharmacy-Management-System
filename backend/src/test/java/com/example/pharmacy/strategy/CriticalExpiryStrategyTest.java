package com.example.pharmacy.strategy;

import com.example.pharmacy.dto.ExpiryNotificationResponse;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CriticalExpiryStrategyTest {

    private CriticalExpiryStrategy strategy;
    private Medicine aspirin;

    @BeforeEach
    void setUp() {
        strategy = new CriticalExpiryStrategy();
        aspirin = Medicine.builder().id(1L).name("Aspirin").build();
    }

    private MedicineExpiry batch(LocalDate expiry, int quantity) {
        return MedicineExpiry.builder()
                .id(10L)
                .medicine(aspirin)
                .batchNumber("B-001")
                .expiryDate(expiry)
                .manufactureDate(expiry.minusYears(2))
                .quantity(quantity)
                .purchasePrice(new BigDecimal("2.50"))
                .build();
    }

    @Test
    void expiredBatchWithStockProducesCriticalNotification() {
        List<ExpiryNotificationResponse> result =
                strategy.processNotifications(List.of(batch(LocalDate.now().minusDays(1), 4)));

        assertEquals(1, result.size());
        ExpiryNotificationResponse n = result.get(0);
        assertEquals("CRITICAL", n.getSeverity());
        assertEquals("DISPOSE_IMMEDIATELY", n.getActionRequired());
        assertEquals(10.0, n.getEstimatedLoss(), 1e-9);
    }

    @Test
    void expiredBatchWithoutStockIsIgnored() {
        assertTrue(strategy.processNotifications(
                List.of(batch(LocalDate.now().minusDays(1), 0))).isEmpty());
    }

    @Test
    void batchExpiringTodayIsNotYetCritical() {
        assertTrue(strategy.processNotifications(
                List.of(batch(LocalDate.now(), 5))).isEmpty());
    }

    @Test
    void hasHighestPriority() {
        assertEquals("CRITICAL_EXPIRY", strategy.getStrategyName());
        assertEquals(100, strategy.getPriority());
    }
}

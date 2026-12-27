package com.example.pharmacy.strategy;

import com.example.pharmacy.dto.ExpiryNotificationResponse;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The three strategies must partition the next 30 days: every batch with stock
 * that expires before day 30 gets exactly one notification.
 */
class ExpiryStrategiesTest {

    private final CriticalExpiryStrategy critical = new CriticalExpiryStrategy();
    private final WarningExpiryStrategy warning = new WarningExpiryStrategy();
    private final AdvisoryExpiryStrategy advisory = new AdvisoryExpiryStrategy();
    private ExpiryNotificationContext context;

    @BeforeEach
    void setUp() {
        context = new ExpiryNotificationContext(List.of(advisory, critical, warning));
    }

    private static MedicineExpiry batch(int daysToExpiry, int qty) {
        Medicine m = Medicine.builder().id(1L).name("Aspirin").build();
        return MedicineExpiry.builder().id(9L).medicine(m).batchNumber("B9")
                .expiryDate(LocalDate.now().plusDays(daysToExpiry)).manufactureDate(LocalDate.now().minusYears(1))
                .quantity(qty).purchasePrice(new BigDecimal("2.00")).build();
    }

    @ParameterizedTest(name = "expires in {0} days -> exactly one notification")
    @ValueSource(ints = {-30, -1, 0, 1, 6, 7, 8, 15, 29})
    void everyBatchInTheNext30DaysGetsExactlyOneNotification(int days) {
        assertEquals(1, context.executeAllStrategies(List.of(batch(days, 5))).size());
    }

    @ParameterizedTest(name = "expires in {0} days -> {1}")
    @CsvSource({"-1, CRITICAL", "0, WARNING", "1, WARNING", "7, WARNING", "8, INFO", "29, INFO"})
    void severityDependsOnTheWindow(int days, String severity) {
        List<ExpiryNotificationResponse> res = context.executeAllStrategies(List.of(batch(days, 5)));
        assertEquals(severity, res.get(0).getSeverity());
    }

    @ParameterizedTest(name = "expires in {0} days -> no notification")
    @ValueSource(ints = {30, 31, 365})
    void batchesFarFromExpiryAreIgnored(int days) {
        assertTrue(context.executeAllStrategies(List.of(batch(days, 5))).isEmpty());
    }

    @ParameterizedTest(name = "no stock, expires in {0} days -> no notification")
    @ValueSource(ints = {-1, 0, 3, 7, 20})
    void batchesWithoutStockAreIgnored(int days) {
        assertTrue(context.executeAllStrategies(List.of(batch(days, 0))).isEmpty());
    }

    @Test
    void warningEstimatesThirtyPercentLossAndAdvisoryNone() {
        assertEquals(3.0, warning.processNotifications(List.of(batch(3, 5))).get(0).getEstimatedLoss(), 1e-9);
        assertEquals(0.0, advisory.processNotifications(List.of(batch(15, 5))).get(0).getEstimatedLoss(), 1e-9);
    }

    @Test
    void notificationsAreOrderedByPriority() {
        List<ExpiryNotificationResponse> res =
                context.executeAllStrategies(List.of(batch(15, 1), batch(3, 1), batch(-3, 1)));
        assertEquals(List.of("CRITICAL", "WARNING", "INFO"),
                res.stream().map(ExpiryNotificationResponse::getSeverity).toList());
    }

    @Test
    void contextDefaultsToTheHighestPriorityStrategy() {
        assertTrue(context.getCurrentStrategyInfo().contains("CRITICAL_EXPIRY"));
        assertEquals(3, context.getAvailableStrategies().size());
        assertTrue(context.getStrategyStatistics().contains("Total Strategies: 3"));
    }

    @Test
    void contextCanSwitchStrategyByName() {
        context.setStrategyByName("ADVISORY_EXPIRY");
        assertEquals(1, context.executeStrategy(List.of(batch(15, 1), batch(-3, 1))).size());
    }

    @Test
    void unknownStrategyNameIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> context.setStrategyByName("NOPE"));
    }

    @Test
    void contextWithoutStrategiesCannotExecute() {
        ExpiryNotificationContext empty = new ExpiryNotificationContext(List.of());
        assertEquals("No strategy selected", empty.getCurrentStrategyInfo());
        assertThrows(IllegalStateException.class, () -> empty.executeStrategy(List.of()));
    }

    @Test
    void namesAndPrioritiesAreStable() {
        assertEquals("WARNING_EXPIRY", warning.getStrategyName());
        assertEquals(50, warning.getPriority());
        assertEquals("ADVISORY_EXPIRY", advisory.getStrategyName());
        assertEquals(10, advisory.getPriority());
    }
}

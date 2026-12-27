package com.example.pharmacy.service;

import com.example.pharmacy.dto.ExpiryNotificationResponse;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import com.example.pharmacy.repository.MedicineExpiryRepository;
import com.example.pharmacy.strategy.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Real strategies and context, only the repository is mocked. */
@ExtendWith(MockitoExtension.class)
class ExpiryNotificationServiceTest {

    @Mock private MedicineExpiryRepository repository;
    private ExpiryNotificationService service;

    @BeforeEach
    void setUp() {
        ExpiryNotificationContext context = new ExpiryNotificationContext(List.of(
                new CriticalExpiryStrategy(), new WarningExpiryStrategy(), new AdvisoryExpiryStrategy()));
        service = new ExpiryNotificationService();
        ReflectionTestUtils.setField(service, "medicineExpiryRepository", repository);
        ReflectionTestUtils.setField(service, "notificationContext", context);
    }

    private static MedicineExpiry batch(long id, int days) {
        return MedicineExpiry.builder().id(id).medicine(Medicine.builder().id(id).name("M" + id).build())
                .batchNumber("B" + id).expiryDate(LocalDate.now().plusDays(days))
                .manufactureDate(LocalDate.now().minusYears(1)).quantity(3).purchasePrice(BigDecimal.ONE).build();
    }

    private void inventory(MedicineExpiry... batches) {
        when(repository.findAll()).thenReturn(List.of(batches));
    }

    @Test
    void allStrategiesLabelEachNotificationWithItsStrategy() {
        inventory(batch(1, -2), batch(2, 3), batch(3, 20), batch(4, 200));

        List<ExpiryNotificationResponse> res = service.getAllNotificationsWithAllStrategies();

        assertEquals(List.of("CRITICAL_EXPIRY", "WARNING_EXPIRY", "ADVISORY_EXPIRY"),
                res.stream().map(ExpiryNotificationResponse::getStrategyUsed).toList());
    }

    @Test
    void urgentMeansCriticalOrWarning() {
        inventory(batch(1, -2), batch(2, 3), batch(3, 20));
        assertEquals(2, service.getUrgentNotifications().size());
        inventory(batch(1, -2), batch(2, 3), batch(3, 20));
        assertEquals(2, service.getUrgentNotificationCount());
    }

    @Test
    void singleStrategyQueriesSwitchTheCurrentStrategy() {
        inventory(batch(1, -2), batch(2, 3), batch(3, 20));

        assertEquals(1, service.getCriticalNotifications().size());
        assertEquals(1, service.getWarningNotifications().size());
        assertEquals(1, service.getAdvisoryNotifications().size());
        assertTrue(service.getCurrentStrategyInfo().contains("ADVISORY_EXPIRY"));
    }

    @Test
    void legacyAliasesMapToTheStrategies() {
        inventory(batch(1, -2), batch(2, 3), batch(3, 20));

        assertEquals("CRITICAL", service.getExpiredNotifications().get(0).getSeverity());
        assertEquals("WARNING", service.getNearExpiryNotifications().get(0).getSeverity());
        assertEquals("INFO", service.getExpiringSoonNotifications().get(0).getSeverity());
        assertEquals(1, service.getExpiryNotifications().size()); // current strategy = advisory
        assertTrue(service.getLowStockNotifications().isEmpty());
    }

    @Test
    void totalCountUsesAllStrategies() {
        inventory(batch(1, -2), batch(2, 0), batch(3, 7), batch(4, 29), batch(5, 30));
        assertEquals(4, service.getTotalNotificationCount());
    }

    @Test
    void summaryIsBuiltFromTheThreeStrategies() throws Exception {
        inventory(batch(1, -2), batch(2, 3), batch(3, 5), batch(4, 20));

        Object summary = service.getNotificationSummary();

        assertEquals(4, summary.getClass().getField("totalNotifications").get(summary));
        assertEquals(3, summary.getClass().getField("urgentNotifications").get(summary));
        assertEquals(2, summary.getClass().getField("warningCount").get(summary));
    }

    @Test
    void strategyCanBeChosenByNameAndUnknownNamesFail() {
        service.setNotificationStrategy("WARNING_EXPIRY");
        assertTrue(service.getCurrentStrategyInfo().contains("WARNING_EXPIRY"));
        assertTrue(service.getStrategyStatistics().contains("Total Strategies: 3"));
        assertThrows(IllegalArgumentException.class, () -> service.setNotificationStrategy("X"));
    }
}

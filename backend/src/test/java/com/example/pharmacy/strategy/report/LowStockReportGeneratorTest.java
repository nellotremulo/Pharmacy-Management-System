package com.example.pharmacy.strategy.report;

import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.Report;
import com.example.pharmacy.entity.ReportType;
import com.example.pharmacy.repository.MedicineRepository;
import com.example.pharmacy.repository.ReportRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LowStockReportGeneratorTest {

    @Mock private ReportRepository reportRepository;
    @Mock private MedicineRepository medicineRepository;
    @InjectMocks private LowStockReportGenerator generator;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        lenient().when(reportRepository.save(any(Report.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Medicine med(long id, int qty, Integer daysToExpiry, String category) {
        return Medicine.builder().id(id).name("M" + id).quantity(qty).price(new BigDecimal("1.50"))
                .category(category)
                .expiryDate(daysToExpiry == null ? null : LocalDate.now().plusDays(daysToExpiry)).build();
    }

    private JsonNode generate(Map<String, Object> params) throws Exception {
        Report r = generator.generateReport(params);
        assertEquals(ReportType.LOW_STOCK, r.getReportType());
        assertNotNull(r.getGeneratedDate());
        return json.readTree(r.getContent());
    }

    @Test
    void summaryCountsLowOutOfStockExpiredAndExpiringSoon() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of(
                med(1, 0, 100, "Pain"),      // out of stock (also low)
                med(2, 10, -3, "Pain"),      // low (== threshold) and expired
                med(3, 11, 10, null),        // not low, expiring soon
                med(4, 50, null, "Cold")));  // fine, no expiry date

        JsonNode s = generate(new HashMap<>()).get("summary");

        assertEquals(4, s.get("totalMedicines").asInt());
        assertEquals(2, s.get("lowStockCount").asInt());
        assertEquals(1, s.get("outOfStockCount").asInt());
        assertEquals(1, s.get("expiredCount").asInt());
        assertEquals(1, s.get("expiringSoonCount").asInt());
        assertEquals(10, s.get("threshold").asInt());
    }

    @Test
    void customThresholdChangesWhatIsLow() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of(med(1, 3, 100, "A"), med(2, 20, 100, "A")));

        JsonNode s = generate(Map.of("threshold", 25)).get("summary");

        assertEquals(2, s.get("lowStockCount").asInt());
        assertEquals(25, s.get("threshold").asInt());
    }

    @Test
    void reportContainsStatusDetailsAndAlerts() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of(med(1, 0, 100, "Pain"), med(2, 5, -1, null)));

        String content = generator.generateReport(new HashMap<>()).getContent();

        assertTrue(content.contains("OUT_OF_STOCK"));
        assertTrue(content.contains("EXPIRED"));
        assertTrue(content.contains("Uncategorized"));
    }

    @Test
    void emptyInventoryGivesAnEmptyReport() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of());
        JsonNode s = generate(new HashMap<>()).get("summary");
        assertEquals(0, s.get("lowStockCount").asInt());
    }

    @Test
    void invalidParametersAreRejected() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> generator.validateParameters(null)),
                () -> assertThrows(IllegalArgumentException.class, () -> generator.validateParameters(Map.of("threshold", "10"))),
                () -> assertThrows(IllegalArgumentException.class, () -> generator.validateParameters(Map.of("threshold", -1))),
                () -> assertTrue(generator.validateParameters(Map.of("threshold", 0))),
                () -> assertTrue(generator.validateParameters(Map.of())));
    }

    @Test
    void generationWrapsInvalidParametersAndSavesNothing() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> generator.generateReport(Map.of("threshold", -5)));
        assertTrue(ex.getMessage().startsWith("Error generating low stock report"));
        verify(reportRepository, never()).save(any());
    }

    @Test
    void metadata() {
        assertEquals(ReportType.LOW_STOCK, generator.getReportType());
        assertNotNull(generator.getGeneratorName());
        assertNotNull(generator.getDescription());
        assertEquals(0, generator.getRequiredParameters().length);
        assertArrayEquals(new String[]{"threshold"}, generator.getOptionalParameters());
    }

    @Test
    void alertsAndRecommendationsFollowTheInventoryState() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of(
                med(1, 0, 100, "Pain"),   // out of stock
                med(2, 3, -2, "Pain"),    // low and expired
                med(3, 50, 10, "Flu"),    // expiring soon, not low
                med(4, 5, null, null),    // low, no expiry date
                med(5, 50, 200, "Flu"))); // healthy

        JsonNode report = generate(new HashMap<>());

        List<String> alertTypes = new java.util.ArrayList<>();
        report.get("criticalAlerts").forEach(a -> alertTypes.add(a.get("type").asText()));
        assertEquals(List.of("OUT_OF_STOCK", "EXPIRED", "EXPIRING_SOON"), alertTypes);
        assertEquals("M1", report.get("criticalAlerts").get(0).get("medicineName").asText());

        List<String> recommendations = new java.util.ArrayList<>();
        report.get("recommendations").forEach(r -> recommendations.add(r.asText()));
        assertEquals(List.of(
                "URGENT: Restock 1 out-of-stock medicines immediately",
                "Remove 1 expired medicines from inventory",
                "Order 3 medicines with low stock levels"), recommendations);

        Map<String, JsonNode> items = new HashMap<>();
        report.get("lowStockItems").forEach(i -> items.put(i.get("name").asText(), i));
        assertEquals("OUT_OF_STOCK", items.get("M1").get("status").asText());
        assertEquals("EXPIRED", items.get("M2").get("status").asText());
        assertEquals(-2, items.get("M2").get("daysUntilExpiry").asInt());
        assertEquals("LOW_STOCK", items.get("M4").get("status").asText());
        assertFalse(items.get("M4").has("daysUntilExpiry"));
        assertTrue(items.get("M4").get("expiryDate").isNull());
        assertEquals(1.5, items.get("M1").get("price").asDouble());
    }

    @Test
    void healthyInventoryGetsTheAllGoodRecommendation() throws Exception {
        when(medicineRepository.findAll()).thenReturn(List.of(med(1, 50, 200, "Pain")));
        JsonNode report = generate(new HashMap<>());
        assertEquals("Stock levels are healthy - no immediate action required",
                report.get("recommendations").get(0).asText());
        assertEquals(1, report.get("recommendations").size());
        assertEquals(0, report.get("criticalAlerts").size());
    }

    @Test
    void expiringSoonWindowIsExclusiveAtBothEnds() throws Exception {
        // Characterisation: (today, today+30) - a batch expiring today or in exactly
        // 30 days is not "expiring soon" here (see testing.md, observations).
        when(medicineRepository.findAll()).thenReturn(List.of(
                med(1, 50, 0, "A"), med(2, 50, 1, "A"), med(3, 50, 29, "A"), med(4, 50, 30, "A")));
        assertEquals(2, generate(new HashMap<>()).get("summary").get("expiringSoonCount").asInt());
    }

    @Test
    void exactMetadata() {
        assertEquals("LOW_STOCK_GENERATOR", generator.getGeneratorName());
        assertEquals(90, generator.getPriority());
        assertTrue(generator.getDescription().startsWith("Inventory analysis"));
    }
}

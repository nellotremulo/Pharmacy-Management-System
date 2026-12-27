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
}

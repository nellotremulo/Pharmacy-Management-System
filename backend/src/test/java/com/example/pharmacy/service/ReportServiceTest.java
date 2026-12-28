package com.example.pharmacy.service;

import static com.example.pharmacy.TestAssertions.assertNotFound;
import com.example.pharmacy.entity.Report;
import com.example.pharmacy.entity.ReportType;
import com.example.pharmacy.repository.ReportRepository;
import com.example.pharmacy.strategy.report.ReportGeneratorManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock private ReportRepository reportRepository;
    @Mock private ReportGeneratorManager manager;
    @Mock private HtmlReportGenerator html;
    @InjectMocks private ReportService service;

    private static Report report(String json) {
        return Report.builder().id(1L).content(json).build();
    }

    @Test
    void htmlForSalesSummaryParsesTheJsonAndUsesTheSalesTemplate() {
        when(manager.generateReport(ReportType.SALES_SUMMARY, null)).thenReturn(report("{\"summary\":{\"totalSales\":3}}"));
        when(html.generateSalesSummaryHtml(anyMap())).thenReturn("<html>sales</html>");

        assertEquals("<html>sales</html>", service.generateHtmlReport(ReportType.SALES_SUMMARY, null));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(html).generateSalesSummaryHtml(data.capture());
        assertTrue(data.getValue().containsKey("summary"));
    }

    @Test
    void htmlForLowStockUsesTheLowStockTemplate() {
        when(manager.generateReport(ReportType.LOW_STOCK, Map.of())).thenReturn(report("{}"));
        when(html.generateLowStockHtml(anyMap())).thenReturn("<html>low</html>");
        assertEquals("<html>low</html>", service.generateHtmlReport(ReportType.LOW_STOCK, Map.of()));
    }

    @Test
    void htmlIsNotSupportedForOtherTypes() {
        when(manager.generateReport(eq(ReportType.INVENTORY_REPORT), any())).thenReturn(report("{}"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.generateHtmlReport(ReportType.INVENTORY_REPORT, Map.of()));
        assertTrue(ex.getMessage().contains("not supported"));
    }

    @Test
    void invalidJsonContentIsReported() {
        when(manager.generateReport(any(), any())).thenReturn(report("not json"));
        assertThrows(RuntimeException.class, () -> service.generateHtmlReport(ReportType.LOW_STOCK, Map.of()));
        verifyNoInteractions(html);
    }

    @Test
    void pdfIsRenderedFromTheHtml() {
        when(manager.generateReport(any(), any())).thenReturn(report("{}"));
        when(html.generateLowStockHtml(anyMap())).thenReturn("<html/>");
        when(html.generatePdfFromHtml("<html/>")).thenReturn(new byte[]{1, 2});

        assertArrayEquals(new byte[]{1, 2}, service.generatePdfReport(ReportType.LOW_STOCK, Map.of()));
    }

    @Test
    void lowStockReportDefaultsTheThresholdToTen() {
        service.generateLowStockReport(null);
        service.generateLowStockReport(3);
        verify(manager).generateReport(ReportType.LOW_STOCK, Map.of("threshold", 10));
        verify(manager).generateReport(ReportType.LOW_STOCK, Map.of("threshold", 3));
    }

    @Test
    void salesSummaryPassesThePeriod() {
        Instant s = Instant.parse("2026-12-01T00:00:00Z"), e = Instant.parse("2026-12-31T00:00:00Z");
        service.generateSalesSummary(s, e);
        verify(manager).generateReport(ReportType.SALES_SUMMARY, Map.of("start", s, "end", e));
    }

    @Test
    void deleteChecksExistenceFirst() {
        when(reportRepository.existsById(9L)).thenReturn(false);
        assertNotFound("Report", () -> service.deleteReport(9L));
        verify(reportRepository, never()).deleteById(any());

        when(reportRepository.existsById(1L)).thenReturn(true);
        service.deleteReport(1L);
        verify(reportRepository).deleteById(1L);
    }

    @Test
    void crudQueriesDelegateToTheRepository() {
        Report r = report("{}");
        when(reportRepository.findAll()).thenReturn(List.of(r));
        when(reportRepository.findById(1L)).thenReturn(Optional.of(r));
        when(reportRepository.findById(2L)).thenReturn(Optional.empty());
        when(reportRepository.findByReportType(ReportType.LOW_STOCK)).thenReturn(List.of(r));

        assertEquals(1, service.getAllReports().size());
        assertSame(r, service.getReportById(1L));
        assertNotFound("Report", () -> service.getReportById(2L));
        assertEquals(1, service.getReportsByType(ReportType.LOW_STOCK).size());
    }

    @Test
    void managerQueriesAreDelegated() {
        when(manager.getAllGeneratorsInfo()).thenReturn(List.of(Map.of()));
        when(manager.getGeneratorInfo(ReportType.LOW_STOCK)).thenReturn(Map.of("a", 1));
        when(manager.getSystemStatistics()).thenReturn(Map.of("totalGenerators", 2));
        when(manager.validateParameters(ReportType.LOW_STOCK, Map.of())).thenReturn(true);
        when(manager.getSingletonInfo()).thenReturn(Map.of("pattern", "Classic Singleton"));

        assertEquals(1, service.getAvailableGenerators().size());
        assertEquals(1, service.getGeneratorInfo(ReportType.LOW_STOCK).get("a"));
        assertEquals(2, service.getGeneratorStatistics().get("totalGenerators"));
        assertTrue(service.validateReportParameters(ReportType.LOW_STOCK, Map.of()));
        assertEquals("Classic Singleton", service.getSingletonInfo().get("pattern"));
        service.generateReportWithManager(ReportType.LOW_STOCK, Map.of());
        verify(manager).generateReport(ReportType.LOW_STOCK, Map.of());
    }
}

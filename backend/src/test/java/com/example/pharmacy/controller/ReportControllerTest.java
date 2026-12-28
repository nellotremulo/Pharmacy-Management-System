package com.example.pharmacy.controller;

import com.example.pharmacy.entity.Report;
import com.example.pharmacy.entity.ReportType;
import com.example.pharmacy.service.ReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ReportController.class)
class ReportControllerTest extends WebLayerTestSupport {

    private static final RequestPostProcessor ADMIN = user("admin").roles("ADMIN");

    @Autowired private MockMvc mvc;
    @MockBean private ReportService service;

    private static Report report() {
        return Report.builder().id(1L).reportType(ReportType.LOW_STOCK).content("{}").build();
    }


    @Test
    void generationIsAdminOnly() throws Exception {
        mvc.perform(post("/api/reports/generate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"LOW_STOCK\"}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/reports").with(user("bob").roles("CUSTOMER"))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void generateWithManagerPassesTypeAndParameters() throws Exception {
        when(service.generateReportWithManager(eq(ReportType.LOW_STOCK), anyMap())).thenReturn(report());

        mvc.perform(post("/api/reports/generate").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reportType\":\"LOW_STOCK\",\"parameters\":{\"threshold\":5}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));
        verify(service).generateReportWithManager(ReportType.LOW_STOCK, Map.of("threshold", 5));
    }

    @Test
    void generateWithManagerErrors() throws Exception {
        mvc.perform(post("/api/reports/generate").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"NOPE\"}")).andExpect(status().isBadRequest());

        when(service.generateReportWithManager(any(), any())).thenThrow(new IllegalStateException("db"));
        mvc.perform(post("/api/reports/generate").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"LOW_STOCK\"}")).andExpect(status().isInternalServerError());
    }

    @Test
    void generatorInformation() throws Exception {
        when(service.getAvailableGenerators()).thenReturn(List.of(Map.of("generatorName", "LOW")));
        when(service.getGeneratorInfo(ReportType.LOW_STOCK)).thenReturn(Map.of("priority", 80));
        when(service.getGeneratorInfo(ReportType.INVENTORY_REPORT)).thenThrow(new IllegalArgumentException("none"));
        when(service.getGeneratorStatistics()).thenReturn(Map.of("totalGenerators", 2));

        mvc.perform(get("/api/reports/generators").with(ADMIN)).andExpect(jsonPath("$[0].generatorName").value("LOW"));
        mvc.perform(get("/api/reports/generators/LOW_STOCK").with(ADMIN)).andExpect(jsonPath("$.priority").value(80));
        mvc.perform(get("/api/reports/generators/INVENTORY_REPORT").with(ADMIN)).andExpect(status().isNotFound());
        mvc.perform(get("/api/reports/generators/stats").with(ADMIN)).andExpect(jsonPath("$.totalGenerators").value(2));
    }

    @Test
    void legacyGenerateDispatchesOnTheType() throws Exception {
        when(service.generateLowStockReport(anyInt())).thenReturn(report());
        when(service.generateSalesSummary(any(), any())).thenReturn(report());

        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"LOW_STOCK\",\"threshold\":3}")).andExpect(status().isOk());
        verify(service).generateLowStockReport(3);

        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"LOW_STOCK\",\"threshold\":null}")).andExpect(status().isOk());
        verify(service).generateLowStockReport(10);

        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"SALES_SUMMARY\",\"start\":\"2026-12-01T00:00:00Z\",\"end\":\"2026-12-31T00:00:00Z\"}"))
                .andExpect(status().isOk());
        verify(service).generateSalesSummary(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T00:00:00Z"));

        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"INVENTORY_REPORT\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void crud() throws Exception {
        when(service.getAllReports()).thenReturn(List.of(report()));
        when(service.getReportById(1L)).thenReturn(report());
        when(service.getReportById(9L)).thenThrow(new RuntimeException("Report not found"));
        when(service.getReportsByType(ReportType.LOW_STOCK)).thenReturn(List.of(report(), report()));
        doThrow(new RuntimeException("Report not found")).when(service).deleteReport(9L);

        mvc.perform(get("/api/reports").with(ADMIN)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/reports/1").with(ADMIN)).andExpect(status().isOk());
        mvc.perform(get("/api/reports/9").with(ADMIN)).andExpect(status().isNotFound());
        mvc.perform(get("/api/reports/type/LOW_STOCK").with(ADMIN)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(delete("/api/reports/1").with(ADMIN)).andExpect(status().isNoContent());
        mvc.perform(delete("/api/reports/9").with(ADMIN)).andExpect(status().isNotFound());
    }

    @Test
    void quickReportsUseDefaults() throws Exception {
        when(service.generateSalesSummary(any(), any())).thenReturn(report());
        when(service.generateLowStockReport(10)).thenReturn(report());

        mvc.perform(post("/api/reports/quick/sales").with(ADMIN)).andExpect(status().isOk());
        verify(service).generateSalesSummary(argThat(s -> s.isBefore(Instant.now())), argThat(e -> !e.isAfter(Instant.now())));
        mvc.perform(post("/api/reports/quick/lowstock").with(ADMIN)).andExpect(status().isOk());

        when(service.generateLowStockReport(10)).thenThrow(new RuntimeException("db"));
        mvc.perform(post("/api/reports/quick/lowstock").with(ADMIN)).andExpect(status().isInternalServerError());
    }

    @Test
    void htmlAndPdfReports() throws Exception {
        when(service.generateHtmlReport(eq(ReportType.LOW_STOCK), anyMap())).thenReturn("<html>low</html>");
        when(service.generatePdfReport(eq(ReportType.LOW_STOCK), anyMap())).thenReturn(new byte[]{'%', 'P'});

        mvc.perform(post("/api/reports/html").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reportType\":\"LOW_STOCK\"}"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string("<html>low</html>"));
        mvc.perform(get("/api/reports/html/lowstock").with(ADMIN)).andExpect(content().string("<html>low</html>"));
        verify(service, times(2)).generateHtmlReport(eq(ReportType.LOW_STOCK), anyMap());

        mvc.perform(post("/api/reports/pdf").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reportType\":\"LOW_STOCK\"}"))
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("LOW_STOCK_report.pdf")));

        mvc.perform(post("/api/reports/pdf").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"NOPE\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void htmlErrorsAreReportedAsPlainText() throws Exception {
        when(service.generateHtmlReport(any(), any())).thenThrow(new RuntimeException("boom"));
        mvc.perform(get("/api/reports/html/sales").with(ADMIN))
                .andExpect(status().isBadRequest()).andExpect(content().string("Error: boom"));
        mvc.perform(get("/api/reports/html/lowstock").with(ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/reports/html").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportType\":\"SALES_SUMMARY\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void htmlSalesReportCoversTheLastThirtyDays() throws Exception {
        when(service.generateHtmlReport(eq(ReportType.SALES_SUMMARY), anyMap())).thenReturn("<html/>");
        mvc.perform(get("/api/reports/html/sales").with(ADMIN)).andExpect(status().isOk());
        verify(service).generateHtmlReport(eq(ReportType.SALES_SUMMARY), argThat(p -> {
            Instant s = (Instant) p.get("start"), e = (Instant) p.get("end");
            return java.time.Duration.between(s, e).toDays() == 30;
        }));
    }

    @Test
    void demoAndSingletonEndpoints() throws Exception {
        when(service.getGeneratorStatistics()).thenReturn(Map.of("totalGenerators", 2));
        when(service.getAvailableGenerators()).thenReturn(List.of());
        when(service.getSingletonInfo()).thenReturn(Map.of("pattern", "Classic Singleton"));
        when(service.verifySingletonPattern()).thenReturn(Map.of("verified", true));

        mvc.perform(get("/api/reports/demo").with(ADMIN)).andExpect(jsonPath("$.systemStatistics.totalGenerators").value(2));
        mvc.perform(get("/api/reports/singleton").with(ADMIN)).andExpect(jsonPath("$.pattern").value("Classic Singleton"));
        mvc.perform(get("/api/reports/singleton/verify").with(ADMIN)).andExpect(jsonPath("$.verified").value(true));

        when(service.getSingletonInfo()).thenThrow(new IllegalStateException("not initialised"));
        when(service.verifySingletonPattern()).thenThrow(new IllegalStateException("not initialised"));
        when(service.getGeneratorStatistics()).thenThrow(new IllegalStateException("x"));
        mvc.perform(get("/api/reports/singleton").with(ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/singleton/verify").with(ADMIN)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/demo").with(ADMIN)).andExpect(status().isBadRequest());
    }

    @Test
    void serviceFailuresBecome500() throws Exception {
        when(service.getAllReports()).thenThrow(new IllegalStateException("db"));
        when(service.getAvailableGenerators()).thenThrow(new IllegalStateException("db"));
        when(service.getGeneratorStatistics()).thenThrow(new IllegalStateException("db"));
        when(service.getReportsByType(any())).thenThrow(new IllegalStateException("db"));
        when(service.generateSalesSummary(any(), any())).thenThrow(new IllegalStateException("db"));

        mvc.perform(get("/api/reports").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(get("/api/reports/generators").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(get("/api/reports/generators/stats").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(get("/api/reports/type/LOW_STOCK").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(post("/api/reports/quick/sales").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"SALES_SUMMARY\"}")).andExpect(status().isInternalServerError());
    }

    @Test
    void responsesCarryTheServiceResult() throws Exception {
        Report r = report();
        when(service.generateLowStockReport(anyInt())).thenReturn(r);
        when(service.generateSalesSummary(any(), any())).thenReturn(r);
        when(service.getReportById(1L)).thenReturn(r);
        when(service.getGeneratorInfo(ReportType.LOW_STOCK)).thenReturn(Map.of("priority", 90));
        when(service.generateHtmlReport(eq(ReportType.SALES_SUMMARY), anyMap())).thenReturn("<html>s</html>");

        mvc.perform(post("/api/reports").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"LOW_STOCK\"}")).andExpect(jsonPath("$.id").value(1));
        mvc.perform(get("/api/reports/1").with(ADMIN)).andExpect(jsonPath("$.reportType").value("LOW_STOCK"));
        mvc.perform(post("/api/reports/quick/sales").with(ADMIN)).andExpect(jsonPath("$.id").value(1));
        mvc.perform(post("/api/reports/quick/lowstock").with(ADMIN)).andExpect(jsonPath("$.id").value(1));
        mvc.perform(get("/api/reports/html/sales").with(ADMIN)).andExpect(content().string("<html>s</html>"));
        mvc.perform(get("/api/reports/generators/LOW_STOCK").with(ADMIN)).andExpect(jsonPath("$.priority").value(90));
    }

    @Test
    void unexpectedCheckedFailuresBecome500() throws Exception {
        when(service.getReportById(5L)).thenAnswer(inv -> { throw new java.io.IOException("io"); });
        when(service.getGeneratorInfo(ReportType.CUSTOMER_ANALYTICS)).thenAnswer(inv -> { throw new java.io.IOException("io"); });
        doAnswer(inv -> { throw new java.io.IOException("io"); }).when(service).deleteReport(5L);

        mvc.perform(get("/api/reports/5").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(get("/api/reports/generators/CUSTOMER_ANALYTICS").with(ADMIN)).andExpect(status().isInternalServerError());
        mvc.perform(delete("/api/reports/5").with(ADMIN)).andExpect(status().isInternalServerError());
    }
}

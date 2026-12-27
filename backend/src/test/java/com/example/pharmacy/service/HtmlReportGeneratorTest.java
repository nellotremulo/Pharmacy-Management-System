package com.example.pharmacy.service;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HtmlReportGeneratorTest {

    private final HtmlReportGenerator generator = new HtmlReportGenerator();

    /** Same shape (and number types) as the JSON written by SalesSummaryReportGenerator. */
    private static Map<String, Object> salesData() {
        Map<String, Object> data = new HashMap<>();
        data.put("period", Map.of("start", "2026-12-01T00:00:00Z", "end", "2026-12-31T00:00:00Z", "days", 30));
        data.put("summary", Map.of("totalSales", 3, "totalRevenue", 120.5, "averageOrderValue", 40.1666));
        data.put("salesAnalytics", Map.of(
                "totalRevenue", 120.5, "totalSalesCount", 3, "averageOrderValue", 40.17, "totalItemsSold", 9,
                "uniqueCustomers", 2, "dailyAverageRevenue", 4.02, "dailyAverageOrders", 0.1,
                "topSellingMedicines", List.of(Map.of("rank", 1, "name", "Aspirin", "category", "Pain",
                        "quantitySold", 6, "revenue", 15.0, "currentStock", 4))));
        data.put("customerAnalytics", Map.of("uniqueCustomers", 2, "averageOrdersPerCustomer", 1.5));
        return data;
    }

    private static Map<String, Object> lowStockData(String medicineName) {
        Map<String, Object> data = new HashMap<>();
        data.put("summary", Map.of("totalMedicines", 10, "lowStockCount", 2, "outOfStockCount", 1, "expiredCount", 0));
        data.put("criticalAlerts", List.of(
                Map.of("severity", "CRITICAL", "type", "OUT_OF_STOCK", "medicineName", medicineName, "message", "0 left"),
                Map.of("severity", "HIGH", "type", "LOW_STOCK", "medicineName", "Ibuprofen", "message", "2 left")));
        Map<String, Object> noExpiry = new HashMap<>(Map.of("name", "Ibuprofen", "category", "Pain",
                "currentStock", 2, "price", 3.5, "status", "LOW_STOCK"));
        noExpiry.put("expiryDate", null);
        data.put("lowStockItems", List.of(
                Map.of("name", medicineName, "category", "Pain", "currentStock", 0, "price", 2.0,
                        "status", "OUT_OF_STOCK", "expiryDate", "2030-01-01"),
                noExpiry));
        data.put("recommendations", List.of("Reorder Aspirin"));
        return data;
    }

    @Test
    void salesHtmlContainsEverySectionWithFormattedNumbers() {
        String html = generator.generateSalesSummaryHtml(salesData());

        assertTrue(html.contains("Aspirin"));
        assertTrue(html.contains("$120.50"), "revenue with two decimals");
        assertTrue(html.contains("$40.17"), "average rounded to cents");
        assertTrue(html.contains("(30 days)"));
        assertTrue(html.contains("1.5"), "orders per customer");
    }

    @Test
    void salesHtmlSkipsMissingOptionalSections() {
        Map<String, Object> data = salesData();
        data.remove("period");
        data.remove("customerAnalytics");
        data.put("salesAnalytics", new HashMap<>(Map.of("totalRevenue", 0.0, "totalSalesCount", 0,
                "averageOrderValue", 0.0, "totalItemsSold", 0, "uniqueCustomers", 0,
                "dailyAverageRevenue", 0.0, "dailyAverageOrders", 0.0)));

        String html = generator.generateSalesSummaryHtml(data);

        assertFalse(html.contains("days)"));
        assertFalse(html.contains("Aspirin"), "no top-medicines table without data");
    }

    @Test
    void lowStockHtmlShowsAlertsItemsAndRecommendations() {
        String html = generator.generateLowStockHtml(lowStockData("Aspirin"));

        assertTrue(html.contains("OUT_OF_STOCK"));
        assertTrue(html.contains("Ibuprofen"));
        assertTrue(html.contains("N/A"), "missing expiry date");
        assertTrue(html.contains("2030-01-01"));
        assertTrue(html.contains("Reorder Aspirin"));
        assertTrue(html.contains("$3.50"));
    }

    @Test
    void lowStockHtmlWithOnlyASummary() {
        String html = generator.generateLowStockHtml(Map.of("summary",
                Map.of("totalMedicines", 0, "lowStockCount", 0, "outOfStockCount", 0, "expiredCount", 0)));
        assertFalse(html.contains("Reorder"));
        assertTrue(html.startsWith("<!DOCTYPE") || html.contains("<html"));
    }

    @Test
    void pdfIsRenderedFromTheHtml() {
        byte[] pdf = generator.generatePdfFromHtml(generator.generateLowStockHtml(lowStockData("Aspirin")));
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    void salesReportCanAlsoBeExportedAsPdf() {
        byte[] pdf = generator.generatePdfFromHtml(generator.generateSalesSummaryHtml(salesData()));
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    void salesHtmlWithoutAnalyticsDoesNotCrash() {
        Map<String, Object> data = salesData();
        data.remove("salesAnalytics");
        assertDoesNotThrow(() -> generator.generateSalesSummaryHtml(data));
    }

    /**
     * Medicine names are written into the HTML without escaping: an admin-entered
     * name becomes markup (stored XSS, OWASP A03) and a name with '&' or '<'
     * breaks the PDF export. Fails on the current code; fixed in Lab 8.
     */
    @Test
    @Disabled("Known vulnerability, fixed in Lab 8 (security)")
    void medicineNamesAreHtmlEscaped() {
        String html = generator.generateLowStockHtml(lowStockData("<script>alert(1)</script>"));
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertDoesNotThrow(() -> generator.generatePdfFromHtml(
                generator.generateLowStockHtml(lowStockData("Bread & Butter"))));
    }

    @Test
    void malformedHtmlCannotBeRenderedAsPdf() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> generator.generatePdfFromHtml("<html><body>"));
        assertTrue(e.getMessage().startsWith("Error generating PDF"));
    }
}

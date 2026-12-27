package com.example.pharmacy.strategy.report;

import com.example.pharmacy.entity.*;
import com.example.pharmacy.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesSummaryReportGeneratorTest {

    @Mock private ReportRepository reportRepository;
    @Mock private SaleRepository saleRepository;
    @Mock private SaleItemRepository saleItemRepository;
    @Mock private DeliveryRepository deliveryRepository;
    @InjectMocks private SalesSummaryReportGenerator generator;

    private final ObjectMapper json = new ObjectMapper();
    private User alice, bob;
    private final Instant start = Instant.parse("2026-12-01T00:00:00Z");
    private final Instant end = Instant.parse("2026-12-10T00:00:00Z");

    @BeforeEach
    void setUp() {
        alice = User.builder().id(1L).username("alice").email("a@x").build();
        bob = User.builder().id(2L).username("bob").email("b@x").build();
        lenient().when(reportRepository.save(any(Report.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(saleItemRepository.getTopSellingMedicines(any(), any())).thenReturn(List.of());
    }

    private Sale sale(User u, String total, SaleStatus status, int items, Delivery delivery) {
        Sale s = Sale.builder().user(u).totalAmount(new BigDecimal(total)).status(status).delivery(delivery).build();
        s.getItems().add(SaleItem.builder().quantity(items).build());
        return s;
    }

    private JsonNode generate(Map<String, Object> params) throws Exception {
        Report r = generator.generateReport(params);
        assertEquals(ReportType.SALES_SUMMARY, r.getReportType());
        return json.readTree(r.getContent());
    }

    @Test
    void salesMetricsOverTheRequestedPeriod() throws Exception {
        when(saleRepository.findBySaleDateBetween(start, end)).thenReturn(List.of(
                sale(alice, "10.00", SaleStatus.COMPLETED, 2, null),
                sale(alice, "20.00", SaleStatus.PENDING, 1, null),
                sale(bob, "5.00", SaleStatus.COMPLETED, 3, null)));

        JsonNode data = generate(Map.of("start", start, "end", end));
        JsonNode m = data.get("salesAnalytics");

        assertEquals(10, data.get("period").get("days").asLong());
        assertEquals(35.0, m.get("totalRevenue").asDouble(), 1e-9);
        assertEquals(3, m.get("totalSalesCount").asInt());
        assertEquals(11.67, m.get("averageOrderValue").asDouble(), 1e-9); // 35/3 rounded half-up
        assertEquals(6, m.get("totalItemsSold").asLong());
        assertEquals(2, m.get("uniqueCustomers").asInt());
        assertEquals(2, m.get("statusBreakdown").get("COMPLETED").get("count").asLong());
        assertEquals(3.5, m.get("dailyAverageRevenue").asDouble(), 1e-9);
    }

    @Test
    void topCustomersAreSortedBySpending() throws Exception {
        when(saleRepository.findBySaleDateBetween(start, end)).thenReturn(List.of(
                sale(bob, "5.00", SaleStatus.COMPLETED, 1, null),
                sale(alice, "10.00", SaleStatus.COMPLETED, 1, null),
                sale(alice, "20.00", SaleStatus.COMPLETED, 1, null)));

        JsonNode top = generate(Map.of("start", start, "end", end)).get("customerAnalytics").get("topCustomers");

        assertEquals("alice", top.get(0).get("username").asText());
        assertEquals(30.0, top.get(0).get("totalSpent").asDouble(), 1e-9);
        assertEquals(15.0, top.get(0).get("averageOrderValue").asDouble(), 1e-9);
        assertEquals("bob", top.get(1).get("username").asText());
    }

    @Test
    void deliveryAnalyticsCountsCompletionAndAverageTime() throws Exception {
        Instant created = Instant.parse("2026-12-02T08:00:00Z");
        Delivery done = Delivery.builder().status(DeliveryStatus.DELIVERED).createdAt(created)
                .deliveryDate(created.plus(10, ChronoUnit.HOURS)).build();
        Delivery pending = Delivery.builder().status(DeliveryStatus.PENDING).createdAt(created).build();
        when(saleRepository.findBySaleDateBetween(start, end)).thenReturn(List.of(
                sale(alice, "1", SaleStatus.COMPLETED, 1, done),
                sale(bob, "1", SaleStatus.COMPLETED, 1, pending),
                sale(bob, "1", SaleStatus.PENDING, 1, null)));

        JsonNode d = generate(Map.of("start", start, "end", end)).get("deliveryAnalytics");

        assertEquals(2, d.get("totalDeliveries").asLong());
        assertEquals(1, d.get("completedDeliveries").asLong());
        assertEquals(50.0, d.get("completionRate").asDouble(), 1e-9);
        assertEquals(10.0, d.get("averageDeliveryTimeHours").asDouble(), 1e-9);
    }

    @Test
    void topSellingMedicinesAreRanked() throws Exception {
        Medicine aspirin = Medicine.builder().id(7L).name("Aspirin").quantity(4).build();
        when(saleRepository.findBySaleDateBetween(start, end)).thenReturn(List.of());
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{aspirin, 12L, new BigDecimal("30.00")});
        when(saleItemRepository.getTopSellingMedicines(start, end)).thenReturn(rows);

        JsonNode top = generate(Map.of("start", start, "end", end)).get("salesAnalytics").get("topSellingMedicines");

        assertEquals(1, top.get(0).get("rank").asInt());
        assertEquals("Aspirin", top.get(0).get("name").asText());
        assertEquals(12, top.get(0).get("quantitySold").asLong());
    }

    @Test
    void noSalesGivesZeroesWithoutDividingByZero() throws Exception {
        when(saleRepository.findBySaleDateBetween(start, end)).thenReturn(List.of());

        JsonNode data = generate(Map.of("start", start, "end", end));

        assertEquals(0.0, data.get("salesAnalytics").get("averageOrderValue").asDouble());
        assertEquals(0.0, data.get("deliveryAnalytics").get("completionRate").asDouble());
        assertEquals(0, data.get("summary").get("totalSales").asInt());
    }

    @Test
    void defaultPeriodIsTheLast30Days() throws Exception {
        when(saleRepository.findBySaleDateBetween(any(), any())).thenReturn(List.of());

        generate(null);

        verify(saleRepository, atLeastOnce()).findBySaleDateBetween(
                argThat(s -> Math.abs(ChronoUnit.DAYS.between(s, Instant.now()) - 30) <= 1), any());
    }

    @Test
    void nonInstantDatesAreIgnored() throws Exception {
        when(saleRepository.findBySaleDateBetween(any(), any())).thenReturn(List.of());
        generate(Map.of("start", "2026-01-01"));
        verify(saleRepository, never()).findBySaleDateBetween(eq(Instant.parse("2026-01-01T00:00:00Z")), any());
    }

    @Test
    void repositoryFailureIsWrapped() {
        when(saleRepository.findBySaleDateBetween(any(), any())).thenThrow(new IllegalStateException("db down"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> generator.generateReport(null));
        assertTrue(ex.getMessage().contains("db down"));
        verify(reportRepository, never()).save(any());
    }

    @Test
    void metadata() {
        assertEquals(ReportType.SALES_SUMMARY, generator.getReportType());
        assertEquals("SALES_SUMMARY_GENERATOR", generator.getGeneratorName());
        assertEquals(100, generator.getPriority());
        assertTrue(generator.validateParameters(null));
        assertTrue(generator.validateParameters(Map.of()));
        assertEquals(0, generator.getRequiredParameters().length);
        assertEquals(0, generator.getOptionalParameters().length);
        assertNotNull(generator.getDescription());
    }
}

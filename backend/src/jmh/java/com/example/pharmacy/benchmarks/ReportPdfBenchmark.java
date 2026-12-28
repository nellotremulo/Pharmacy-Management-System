package com.example.pharmacy.benchmarks;

import com.example.pharmacy.service.HtmlReportGenerator;
import org.openjdk.jmh.annotations.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Low-stock report export: HTML rendering and HTML-to-PDF conversion. */
@Warmup(iterations = 3, time = 2, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
public class ReportPdfBenchmark {

    @Param({"10", "200"})
    public int items;

    private final HtmlReportGenerator generator = new HtmlReportGenerator();
    private Map<String, Object> data;
    private String html;

    @Setup(Level.Trial)
    public void setUp() {
        data = new HashMap<>();
        data.put("summary", Map.of("totalMedicines", items, "lowStockCount", items,
                "outOfStockCount", 1, "expiredCount", 0));
        data.put("criticalAlerts", List.of(Map.of("severity", "CRITICAL", "type", "OUT_OF_STOCK",
                "medicineName", "Aspirin", "message", "0 left")));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < items; i++) {
            rows.add(Map.of("name", "Medicine " + i, "category", "General", "currentStock", i % 10,
                    "price", 3.5, "status", "LOW_STOCK", "expiryDate", "2027-06-30"));
        }
        data.put("lowStockItems", rows);
        data.put("recommendations", List.of("Reorder low-stock items"));
        html = generator.generateLowStockHtml(data);
    }

    @Benchmark
    public String renderHtml() {
        return generator.generateLowStockHtml(data);
    }

    @Benchmark
    public byte[] htmlToPdf() {
        return generator.generatePdfFromHtml(html);
    }
}

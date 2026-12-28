package com.example.pharmacy.benchmarks;

import com.example.pharmacy.dto.ExpiryNotificationResponse;
import com.example.pharmacy.entity.Medicine;
import com.example.pharmacy.entity.MedicineExpiry;
import com.example.pharmacy.strategy.AdvisoryExpiryStrategy;
import com.example.pharmacy.strategy.CriticalExpiryStrategy;
import com.example.pharmacy.strategy.WarningExpiryStrategy;
import org.openjdk.jmh.annotations.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * The daily expiry job: the three notification strategies over all batches.
 * Batches are spread over -60..+90 days, so every strategy has work to do.
 */
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class ExpiryNotificationBenchmark {

    @Param({"100", "10000"})
    public int batches;

    private List<MedicineExpiry> medicines;
    private final CriticalExpiryStrategy critical = new CriticalExpiryStrategy();
    private final WarningExpiryStrategy warning = new WarningExpiryStrategy();
    private final AdvisoryExpiryStrategy advisory = new AdvisoryExpiryStrategy();

    @Setup(Level.Trial)
    public void setUp() {
        Random random = new Random(42);   // fixed seed: same data in every fork
        LocalDate today = LocalDate.now();
        medicines = new ArrayList<>(batches);
        for (int i = 0; i < batches; i++) {
            Medicine medicine = Medicine.builder().id((long) i).name("Medicine " + i)
                    .price(BigDecimal.TEN).quantity(100).category("General").build();
            medicines.add(MedicineExpiry.builder().id((long) i).medicine(medicine)
                    .batchNumber("B" + i).expiryDate(today.plusDays(random.nextInt(151) - 60))
                    .manufactureDate(today.minusYears(1)).quantity(1 + random.nextInt(50))
                    .purchasePrice(new BigDecimal("4.50")).build());
        }
    }

    @Benchmark
    public List<ExpiryNotificationResponse> criticalStrategy() {
        return critical.processNotifications(medicines);
    }

    @Benchmark
    public List<ExpiryNotificationResponse> warningStrategy() {
        return warning.processNotifications(medicines);
    }

    @Benchmark
    public List<ExpiryNotificationResponse> advisoryStrategy() {
        return advisory.processNotifications(medicines);
    }
}

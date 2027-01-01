package com.example.pharmacy.benchmarks;

import com.example.pharmacy.security.JwtUtil;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;

import java.util.concurrent.TimeUnit;

/**
 * The JWT validation of JwtBenchmark, but with no fixed warm-up: AMBER's
 * {@code @DynamicHalt} asks a time-series classifier (the JPT service) after
 * each warm-up iteration whether the measurements are steady, and stops the
 * warm-up as soon as they are. Compare the warm-up iterations it used and the
 * score with the fixed 3 x 1 s warm-up of JwtBenchmark.
 */
// Short warm-up iterations: the classifier judges windows of 100 iterations,
// so with JMH's default 10 s iterations the first decision would come after ~17 min.
// The iteration count is only the minimum: AMBER decides when to stop.
@Warmup(iterations = 5, time = 200, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
@DynamicHalt(model = "oscnn")
public class AmberBenchmark {

    private JwtUtil jwtUtil;
    private String token;

    @Setup(Level.Trial)
    public void setUp() {
        jwtUtil = new JwtUtil();
        token = jwtUtil.generateToken("pharmacist@example.com", "PHARMACIST");
    }

    @Benchmark
    public void validateRequest(Blackhole bh) {
        String username = jwtUtil.extractUsername(token);
        bh.consume(jwtUtil.isTokenValid(token, username));
    }
}

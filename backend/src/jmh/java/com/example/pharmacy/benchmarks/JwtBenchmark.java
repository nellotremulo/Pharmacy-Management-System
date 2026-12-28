package com.example.pharmacy.benchmarks;

import com.example.pharmacy.security.JwtUtil;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;

import java.util.concurrent.TimeUnit;

/**
 * The JWT work done for every authenticated request.
 * {@link #validateRequest} mirrors JwtAuthFilter: extractUsername, then isTokenValid.
 */
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(2)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class JwtBenchmark {

    private JwtUtil jwtUtil;
    private String token;

    @Setup(Level.Trial)
    public void setUp() {
        jwtUtil = new JwtUtil();
        token = jwtUtil.generateToken("pharmacist@example.com", "PHARMACIST");
    }

    @Benchmark
    public String generateToken() {
        return jwtUtil.generateToken("pharmacist@example.com", "PHARMACIST");
    }

    @Benchmark
    public void validateRequest(Blackhole bh) {
        String username = jwtUtil.extractUsername(token);
        bh.consume(jwtUtil.isTokenValid(token, username));
    }
}

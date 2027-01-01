# Microbenchmarking (JMH)

## Setup

JMH 1.37 lives in a Maven profile, so the normal build and CI are unchanged:

```bash
cd backend
mvn -Pjmh -Dmaven.test.skip=true package       # -> target/benchmarks.jar
java -jar target/benchmarks.jar                 # all benchmarks
java -jar target/benchmarks.jar JwtBenchmark -rf json -rff jmh-results/x.json
```

Benchmarks are in `backend/src/jmh/java`, results in `backend/jmh-results/`. They run locally, not in CI: shared runners are too noisy for microsecond comparisons (see below).

## What we benchmark and why

| Benchmark | Why |
|---|---|
| `JwtBenchmark.validateRequest` | runs on **every** authenticated request (`JwtAuthFilter`: `extractUsername` then `isTokenValid`) |
| `JwtBenchmark.generateToken` | every login |
| `ExpiryNotificationBenchmark` (3 strategies, 100 / 10 000 batches) | the daily expiry job scans all batches |
| `ReportPdfBenchmark` (10 / 200 items) | report export: HTML rendering and HTML-to-PDF, the slowest operation (ms) |

Configuration: `@Warmup(3 x 1 s)` (PDF: 3 x 2 s), `@Measurement(5 x 2 s)`, `@Fork(2)`, `Mode.AverageTime`. Two forks separate JVM variance from iteration noise. Data is built in `@Setup(Level.Trial)` with a fixed random seed, and results are returned or sent to a `Blackhole` so the JIT cannot remove the work.

## Results and improvements

Before and after are run **back to back** on the same machine (8 cores, JDK 17):

| Benchmark | Before | After | |
|---|---|---|---|
| `validateRequest` | 318 ± 62 µs | **10.1 ± 0.8 µs** | **31× faster** |
| `criticalStrategy`, 10 000 batches | 4680 ± 471 µs | 3893 ± 127 µs | −17% |
| `criticalStrategy`, 100 batches | 39.4 ± 2.4 µs | 33.4 ± 2.4 µs | −15% |
| `generateToken` (unchanged code) | 33.6 ± 4.9 µs | 35.5 ± 8.6 µs | same |
| `htmlToPdf`, 10 / 200 items | 22 ms / 258 ms | – | not changed |

1. **JWT (commit `990d88d`).** A request parsed the token **three times**, and every parse decoded the key and built a new `JwtParser` (with its JSON deserializer). Now the key and the thread-safe parser are fields, and `isTokenValid` parses once. Generation did not change, which confirms the cost was in building the parser.
2. **Critical strategy (`3d580b4`).** It called `LocalDate.now()` for each batch. It now reads it once, like the other strategies, which also gives every batch the same "today" if the job runs across midnight.

**Measurement lesson.** The first baseline was taken while the PC was busier. The strategies I had *not* changed also looked 40% slower, which showed the noise. I repeated the comparison with both versions run back to back. Only differences larger than the error intervals are claimed.

**Bottleneck not fixed.** PDF export grows with report size (22 → 258 ms). Acceptable for an on-demand report.

## JU2JMH

JU2JMH converted `JwtUtilTest` and `StockLevelTest` into nested `_Benchmark` classes (9 benchmarks, `jmh-results/ju2jmh.json`). Findings:
- It converts only **public** `@Test` methods (JUnit 4 style), so the two classes were made public. Parameterized tests are skipped.
- The generated code has no run configuration. JMH defaults (5 forks × 5 × 10 s warm-up + measurement) would take ~8 min per method, so we added 3 × 1 s / 5 × 1 s / 1 fork.
- It measures the **test**, not the production path: a new test instance (so a new `JwtUtil`, key and parser) is created per invocation, plus assertions. JWT tests take 120–215 µs versus 10 µs in `JwtBenchmark`. Useful for finding slow tests, less for the application hot path.

## AMBER

`AmberBenchmark` (profile `-Pjmh,amber`, AMBER's `jmh-core 1.37-extended` installed locally) repeats `validateRequest` with `@DynamicHalt(model = "oscnn")` instead of a fixed warm-up. The JPT classifier runs in Docker (`jpt-service`, localhost:5001). Run: `java -jar target/benchmarks.jar AmberBenchmark -hmodel oscnn`.

| | Fixed warm-up (`JwtBenchmark`) | AMBER |
|---|---|---|
| warm-up | 3 × 1 s per fork | stopped after 104 and 107 × 200 ms |
| score | 10.1 ± 0.8 µs | 11.2 ± 0.7 µs |

The first warm-up iteration took 297 and 708 µs: the cold JVM is 30–90× slower, so warm-up is needed. Both scores agree within about the error.

Problems solved: the annotation processor must use AMBER's `jmh-core`, otherwise the runner rejects the benchmark list. The classifier needs **100 iterations** per window, so default 10 s iterations would delay the first decision by ~17 min. The service crashed importing TensorFlow and then PyTorch in one process, so we start it with `import torch` first. In AMBER's `setup.py` all three model names load the FCN network.

## Lessons learned

- Measure before optimizing: the JWT hotspot was invisible in tests and 31× slower than needed.
- Error intervals matter. A change is real only if the intervals do not overlap, and background load can fake a 40% "improvement".
- Generated benchmarks (JU2JMH) need review: they benchmark tests, with their setup.

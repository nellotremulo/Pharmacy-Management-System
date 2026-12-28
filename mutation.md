# Mutation testing (PIT)

## Configuration

`backend/pom.xml` uses **pitest-maven 1.30.2** with **pitest-junit5-plugin 1.2.3** (runs our JUnit Jupiter tests).

| Setting | Value | Why |
|---|---|---|
| `targetClasses` / `targetTests` | `com.example.pharmacy.*` | the whole backend and all its tests |
| `excludedClasses` | `PharmacyApplication`, `util.*` | same exclusions as JaCoCo |
| mutators | PIT defaults | conditionals boundary, negate conditionals, math, increments, void calls, return values |
| `avoidCallsTo` | `java.io.PrintStream`, `java.lang.Throwable` | lines that only print are not mutated (see below) |
| `mutationThreshold` | **80** | quality gate: fails below 80% killed |
| `coverageThreshold` | **80** | fails below 80% line coverage |
| `timeoutConstant` / `timeoutFactor` | 5000 ms / 1.5 | a mutant that loops forever is counted as killed (timed out) |
| `threads` | 4 | the full run takes about 4 minutes |
| `outputFormats` | HTML, XML | HTML to read, XML for the CI summary |

PIT is not bound to the Maven lifecycle. Run it with `mvn test-compile org.pitest:pitest-maven:mutationCoverage` (report in `target/pit-reports/index.html`). In CI it has **its own workflow**, `mutation.yml`, because it runs every test once per mutant. It runs on demand, every Monday and when backend code on `main` changes. It enforces the gate, writes the score to the job summary and uploads the report as an artifact.

## Results

| Run | Mutants | Killed | Score | Test strength |
|---|---|---|---|---|
| First run | 786 | 536 | 68% | 71% |
| Logging lines excluded | 704 | 535 | 76% | 79% |
| **After improving the tests** | **704** | **624** | **89%** | **90%** |

Final: 624 killed, 70 survived, 10 with no coverage.

## Patterns in the survivors, and what we did

1. **Equivalent mutants in logging (84 of the first 250 survivors).** "Removed call to `PrintStream.println`" cannot be detected by any test, because nothing observable changes. We told PIT not to mutate those lines (`avoidCallsTo`), as it already does for logging frameworks.
2. **Weak exception oracles.** `assertThrows(RuntimeException.class, ...)` also accepts a `NullPointerException`. So the mutant "the not-found lambda returns `null` instead of the exception" survived in every service. We added `TestAssertions.assertNotFound`, which checks the exact type and the message.
3. **Status-only assertions in controllers.** The tests checked `200 OK` but not the body, so "return `null` instead of the response" survived. They now check the JSON or the message.
4. **Untested branches of a big method.** In `updateMedicineExpiry`, each `if (field != null) set...` needed a request with every field, and one with none.

## What survives now

| Area | Survivors | Reason |
|---|---|---|
| `SalesSummaryReportGenerator` (averages) | 19 | `days > 0 ? x / days : 0` is false only when `start > end`, an input nobody rejects (see testing.md) and no test uses. The rest are percentages not asserted to the decimal. |
| `HtmlReportGenerator` | 10 | tests look for key values in the HTML, not at every section/CSS string |
| `SaleService`, `DeliveryService` | 12 | lazy-loading blocks: equivalent without Hibernate |
| `ReportGeneratorManager` | 6 | statistics maps and the priority tie-break (`>` vs `>=` with equal priorities) |
| `SecurityConfig` | 2 | `securityFilterChain` and `authenticationManager` returning `null`: only detectable by starting the full context |

## Improvement plan

1. **Assert percentages exactly** in the sales summary (status breakdown, items per order) and add a test with two generators of equal priority. This would kill about 15 more mutants.
2. **Integration tests with a database**, as in the coverage plan, for the lazy-loading code and the security filter chain.
3. **Raise `mutationThreshold` to 85%** once those exist, and watch the trend in the weekly run.
4. **Replace `System.out` with SLF4J.** This is cleaner logging, and PIT would ignore it by default without any `avoidCallsTo`.

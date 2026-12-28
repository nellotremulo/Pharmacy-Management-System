# Testing

The backend has **293 JUnit tests** (287 run, 6 disabled on purpose, see below; the tests added in Lab 4 are described in [coverage.md](coverage.md) and [mutation.md](mutation.md)). They run in CI on every push (`mvn -B clean test`) and their Surefire reports are uploaded as an artifact.

## Tools

| Tool | Version | Use |
|---|---|---|
| JUnit Jupiter | 6.1.3 | tests, `@Nested`, `@ParameterizedTest` |
| Mockito | 5.24.0 | test doubles for repositories and collaborators |
| Spring Boot Test / Security Test | 3.2.6 | `@WebMvcTest`, `MockMvc`, `user().roles()` |

JUnit and Mockito BOMs are imported before the Spring Boot BOM so they override its older versions; Surefire 3.2.5 is pinned because older Surefire versions silently skip JUnit 5+ tests.

## Strategy

- **Unit tests (services, strategies, entities)**: the class under test is real, its repositories are mocked with `@Mock`/`@InjectMocks`. No database, no Spring context: each class runs in milliseconds.
- **Collaboration with real objects**: the notification service runs on the *real* three expiry strategies, so the test checks their combined behaviour, not just a delegation.
- **Web-layer tests**: `@WebMvcTest` loads one controller with the *real* `SecurityConfig`, JWT filter and `JwtUtil`; services are `@MockBean`. They check HTTP status codes, JSON bodies and access rules (anonymous 401, customer 403, admin 200, a real signed JWT accepted, a forged one rejected).

| Area | Tests |
|---|---|
| Sales (stock, totals, status, cancel) | 24 |
| Expiry (entity, service, strategies, notifications) | 66 |
| Medicines, users, deliveries | 31 |
| Reports (generators, manager, service) | 34 |
| JWT | 5 |
| Controllers (auth, medicine, sale) | 23 |
| Security findings (disabled) | 4 |

## Techniques

- **Boundary value analysis** on dates: expiry at day -1, 0, 1, 6, 7, 8, 29, 30, 31 (`@CsvSource`).
- **Partition property**: for every day from -30 to 29 a batch must get *exactly one* notification from the three strategies.
- **Equivalence classes** on input: positive, zero, negative and `null` quantities; valid and unknown sale status.
- **Interaction checks**: `verify(..., never())` that nothing is saved on invalid input, `inOrder` for stock restore before delete, `ArgumentCaptor` to inspect what is saved.
- **FIRST**: tests are Fast (no DB), Independent (the report-manager singleton is reset by reflection before and after each test), Repeatable (dates relative to `LocalDate.now()`), Self-validating and written with the code they test.

## Bugs found by the tests

| # | Bug | Fix |
|---|---|---|
| 1 | `createSale` accepted quantity 0, negative or `null`: a sale of -50 units *increased* stock | `SaleService` rejects non-positive quantities |
| 2 | A batch expiring **today** or **in exactly 7 days** got no notification: the strategy windows left gaps | `WarningExpiryStrategy` now covers `[today, today+7]` |

Both were found by a failing test first, then fixed (commits `fb65f5d`, `45218e1`).

## Security findings (disabled tests)

`SecurityConfig` marks almost every `/api/**` path as `permitAll`, so the only protection is `@PreAuthorize` on each method. `AccessControlFindingsTest` states the secure behaviour for four endpoints; each test **fails on the current code** (verified) and is `@Disabled` until the fixes in the security lab, after which they become regression tests:

1. `POST /api/auth/create-admin` is public and resets the admin password to `123456` (OWASP A01/A07).
2. `GET /api/reports/html/sales` and `POST /api/reports/html` expose sales data without login (A01).
3. `GET /api/auth/test-user/{name}` lets anyone enumerate usernames (A07).
4. Login errors say whether the username or the password was wrong (A07).

## Other observations

- `MedicineService` calls a medicine "expiring soon" within 7 days, `MedicineExpiry` within 1-30 days: a batch expiring today is neither expired nor expiring soon for the entity. Candidate for a JML contract.
- The sales summary accepts `start > end` without validation.
- The low-stock report counts "expiring soon" in `(today, today+30)`, exclusive at both ends: a third definition besides the two above.
- With the database down, login answers 401 instead of 503.

Lab 4 added two more findings: a customer can read any sale by id (IDOR, A01) and medicine names are not HTML-escaped in the reports (stored XSS, A03). It also found a third bug: the PDF export never worked (see coverage.md).

## Run

```bash
cd backend
mvn test                                  # all tests
mvn test -Dtest=SaleServiceTest           # one class
```

# Formal verification (JML + OpenJML)

## Setup

- **OpenJML 21.0.30** (official release, bundles a JDK 21 and the Z3 prover).
- The release is built for Ubuntu 24.04. Locally (Ubuntu 22.04, glibc too old) it runs in a `ubuntu:24.04` Docker container with the project mounted. In CI, `jml.yml` runs on `ubuntu-24.04` and caches the download.
- Scripts: `backend/jml/run-esc.sh` (static proof) and `backend/jml/run-rac.sh` (runtime checks). Both read the launcher path from `OPENJML`.

**What we verify and why.** OpenJML cannot reason about Spring proxies and JPA entities (delombok would solve only Lombok). Following the lab guide, we extracted the business rules into framework-free classes in `com.example.pharmacy.domain`. The services **call** them (`SaleService`, `MedicineService`, `MedicineExpiryService`, `MedicineExpiry`, `LowStockReportGenerator`), so the verified contracts are the ones the application runs.

## Specifications

**`ExpiryPolicy`**. One definition of the expiry windows, on the days left before expiry.
- `isExpired`: `ensures \result <==> d < 0`.
- `isExpiringSoon`: `ensures \result <==> 0 <= d && d <= 30`.
- `isNearExpiry`: `ensures \result <==> 0 <= d && d <= 7`, plus `ensures \result ==> isExpiringSoon(d)` (a sub-window).
- `statusFor`: `\result != null`. EXPIRED ⇔ expired, EXPIRING_SOON ⇔ expiring soon, ACTIVE ⇔ `d > 30`. Together they form a **partition**: exactly one status for every input.

**`StockLevel`**. Units in stock, an immutable value object.
- Class **invariant** `quantity >= 0`.
- Constructor: `normal_behavior` for `quantity >= 0`, `exceptional_behavior` `signals_only IllegalArgumentException` otherwise.
- `remove(n)`: requires `0 < n <= quantity`, ensures `\result.quantity == quantity - n`. Otherwise it throws.
- `add(n)`: requires `0 < n <= Integer.MAX_VALUE - quantity`, ensures `\result.quantity == quantity + n`. Otherwise it throws.

**`OrderRules.firstNonPositive(int[] q)`**.
- Precondition: `q != null`.
- Postconditions: `-1 <= \result < q.length`; `\result == -1 <==> (\forall i; q[i] > 0)`; if `\result >= 0`, `q[\result] <= 0` and every earlier element is positive.
- The loop has a **loop invariant** (`maintaining 0 <= k <= q.length` and `\forall i < k; q[i] > 0`) and a **variant** (`decreases q.length - k`).

## ESC results

```
Valid: 14   Invalid: 0   Timeout: 0   Classes: 4 proved of 4   (~4 s)
```

To check that the prover catches real mistakes, we ran ESC on three deliberately wrong versions:

| Change | ESC report |
|---|---|
| `add` without the overflow bound (precondition only `n > 0`) | `ArithmeticOperationRange: overflow in int sum`. A cancelled sale could wrap the stock to a negative number |
| `statusFor` with the old `MedicineService` rule (EXPIRING_SOON only for 0–6 days) | postcondition `(\result == EXPIRING_SOON) <==> isExpiringSoon(d)` cannot be established |
| loop without the quantified invariant | the `\forall` postconditions cannot be established |

This shaped the final contract: `add` rejects an overflow, and `SaleService.cancelSale` uses it.

## RAC results

`run-rac.sh` compiles the classes with `openjml -rac` and runs `JmlRacDriver`. It makes 30 contract-checked calls on every boundary (`Long.MIN_VALUE`, -1, 0, 1, 7, 8, 29, 30, 31, `Long.MAX_VALUE`; stock 0 and `Integer.MAX_VALUE`) and four rejected operations. Result: **no violations**. The script fails if any `verify: JML ... is false` appears.
- `run-rac.sh misuse` calls `firstNonPositive(null)`. RAC reports **"JML precondition is false"** before the `NullPointerException`, so the caller is blamed, not the method.
- RAC on the wrong `statusFor` reports **"JML postcondition is false"** at 8 days.

## What the specifications found in the application

Writing one contract for "expiring" exposed **four different windows** in the code:

| Where | Before | After |
|---|---|---|
| `MedicineService` (status on save) | expiring 0–6 days | 0–30 |
| `MedicineExpiry` and the status job | 1–30 | 0–30 |
| Low-stock report | 1–29 | 0–30 |
| near expiry | 0–6 | 0–7 |

The visible bug: `updateExpiryStatuses` left a batch **expiring today as ACTIVE**. Everything now goes through `ExpiryPolicy` (commit `a992fb7`). The JUnit tests were updated to the single rule.

## Verified and not verified

- **Verified (ESC + RAC):** all 14 methods of `ExpiryPolicy`, `StockLevel`, `OrderRules` and `ExpiryStatus`.
- **Not verified:** the services (Spring, JPA, `LocalDate.now()`). They delegate to the contracts, and the JUnit tests cover that delegation.

## Lessons learned

- A precise postcondition is a requirement. "Expiring soon" could not be written once without deciding the bounds, and deciding them revealed the inconsistency.
- ESC needs help on loops: without the invariant, correct code cannot be proven.
- Overflow is invisible to tests with normal values. ESC checks every `int`.
- Formal tools fit small pure classes: isolating the rules from the framework also made unit testing easier.

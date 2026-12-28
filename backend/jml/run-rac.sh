#!/bin/sh
# Runtime assertion checking (RAC): compile the domain classes with the
# contracts turned into runtime checks, then run the driver.
# Fails if any JML assertion is violated at runtime.
# Usage: jml/run-rac.sh [misuse]   (misuse = also call outside a precondition)
set -e
cd "$(dirname "$0")/.."
OPENJML="${OPENJML:-openjml}"
OUT="${RAC_OUT:-target/rac}"
mkdir -p "$OUT"
"$OPENJML" -rac -d "$OUT" -sourcepath src/main/java:src/jml/java \
  src/main/java/com/example/pharmacy/domain/*.java \
  src/main/java/com/example/pharmacy/entity/ExpiryStatus.java \
  src/jml/java/com/example/pharmacy/domain/JmlRacDriver.java
LOG="$OUT/rac.log"
"$(dirname "$OPENJML")/openjml-java" -cp "$OUT" com.example.pharmacy.domain.JmlRacDriver "$@" > "$LOG" 2>&1 || true
cat "$LOG"
if grep -q "verify: JML" "$LOG"; then
  echo "RAC: JML assertion violated at runtime" >&2
  exit 1
fi
echo "RAC: no JML violations"

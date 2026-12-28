#!/bin/sh
# Static verification (ESC) of the JML-specified domain classes.
# OPENJML: path of the openjml launcher (default: openjml on the PATH).
set -e
cd "$(dirname "$0")/.."
OPENJML="${OPENJML:-openjml}"
"$OPENJML" -esc -progress -sourcepath src/main/java \
  src/main/java/com/example/pharmacy/domain/ExpiryPolicy.java \
  src/main/java/com/example/pharmacy/domain/StockLevel.java \
  src/main/java/com/example/pharmacy/domain/OrderRules.java \
  src/main/java/com/example/pharmacy/entity/ExpiryStatus.java

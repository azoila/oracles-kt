#!/usr/bin/env bash
# The gap check for an oracle: mutate only what the oracle lists in its
# literal `owns`, run only that oracle's tests, and report per owned function
# what the laws caught (killed), missed (survived) or never reached (no
# coverage). Run it from the root of the build that holds the oracle:
#
#   path/to/oracles-kt/gap-check/gaps.sh com.example.FooOracle [more test classes…]
#
# Extra test classes (calibrations living elsewhere) may follow the oracle;
# they run too, but `owns` comes from the first one only.
# ORACLE_GAPS_PLATFORM=android|jvm overrides where the tests run (default:
# android when the module has Android code); ORACLE_GAPS_JVM_ARGS passes JVM
# flags to the mutated test runs (comma-separated).
# Report: <module>/build/oracle-gaps/<Oracle>/summary.md (+ Pitest's HTML).
set -euo pipefail
[ $# -ge 1 ] || { sed -n 2,16p "$0"; exit 2; }
exec python3 "$(dirname "$0")/gaps.py" "$@"

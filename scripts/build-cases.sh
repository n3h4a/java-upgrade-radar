#!/usr/bin/env bash
# Regenerates site/cases/: the radar's report for each showcase project at the commit before its Boot 3
# migration, plus the evaluation numbers for every project in eval/cases.tsv. Run scripts/evaluate.sh first
# (same cache directory); the results are committed so the site build needs no network.
#
#   scripts/build-cases.sh [cache-dir]
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
cache="${1:-${TMPDIR:-/tmp}/radar-eval}"
jar="$here/cli/target/java-upgrade-radar.jar"
mkdir -p "$here/site/cases"
for name in petclinic petclinic-microservices mall-swarm fineract; do
  before=$(awk -F'\t' -v n="$name" '$1 == n {print $3}' "$here/eval/cases.tsv")
  git -C "$cache/$name" checkout -q -f "$before"
  java -jar "$jar" --format json --target-java 21 "$cache/$name" > "$here/site/cases/$name.full.json" 2>/dev/null
done
node "$here/scripts/cases-index.mjs" "$here"
rm -f "$here"/site/cases/*.full.json

#!/usr/bin/env bash
# Runs the radar on real open-source projects as they were just before their Spring Boot 3 migration and
# compares the files it says must change with the files the migration actually changed.
#
#   scripts/evaluate.sh [cache-dir]
#
# Needs git, Java 21 and a built CLI (mvn -q package -DskipTests). Clones are blobless and cached.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
jar="$here/cli/target/java-upgrade-radar.jar"
cache="${1:-${TMPDIR:-/tmp}/radar-eval}"
out="$here/eval/results"
mkdir -p "$cache" "$out"
[ -f "$jar" ] || { echo "build the CLI first: mvn -q package -DskipTests" >&2; exit 2; }

printf '| Project | Set | Predicted | Changed | Correct | Precision | Recall | Recall (files that existed) |\n'
printf '|---|---|---:|---:|---:|---:|---:|---:|\n'
grep -v '^#' "$here/eval/cases.tsv" | while IFS=$'\t' read -r name repo before after set notes; do
  [ -n "$name" ] || continue
  dir="$cache/$name"
  if [ ! -d "$dir/.git" ]; then
    git clone -q --filter=blob:none "$repo" "$dir"
  fi
  git -C "$dir" checkout -q -f "$before"
  git -C "$dir" diff --no-renames --name-only "$before" "$after" > "$out/$name.changed.txt"
  git -C "$dir" diff --no-renames --name-only --diff-filter=MD "$before" "$after" > "$out/$name.existing.txt"
  java -jar "$jar" compare --changed "$out/$name.changed.txt" --target-java 17 --up-to BOOT_3 --list "$dir" \
    > "$out/$name.txt" 2>/dev/null
  all=$(head -1 "$out/$name.txt")
  existing=$(java -jar "$jar" compare --changed "$out/$name.existing.txt" --target-java 17 --up-to BOOT_3 "$dir" 2>/dev/null)
  p=$(awk '{print $2}' <<<"$all"); a=$(awk '{print $4}' <<<"$all"); c=$(awk '{print $6}' <<<"$all")
  prec=$(awk '{print $8}' <<<"$all"); rec=$(awk '{print $10}' <<<"$all"); rex=$(awk '{print $10}' <<<"$existing")
  printf '| %s | %s | %s | %s | %s | %s | %s | %s |\n' "$name" "$set" "$p" "$a" "$c" "$prec" "$rec" "$rex"
done

#!/usr/bin/env bash
#
# Fails when two Flyway migrations share the same version number, or when a
# SQL file is named so that Flyway would silently skip it.
#
# Git does not flag a conflict when two branches add migrations with the same
# version but different descriptions (e.g. V43__a.sql and V43__b.sql), yet
# Flyway refuses to start with "Found more than one migration with version 43".
#
# Usage: scripts/check-migration-versions.sh [migration-dir]

set -euo pipefail

MIGRATION_DIR="${1:-src/main/resources/db/migration}"

if [[ ! -d "$MIGRATION_DIR" ]]; then
  echo "Migration directory not found: $MIGRATION_DIR" >&2
  exit 1
fi

# Flyway silently ignores SQL files that do not follow its naming pattern
# (e.g. V44_add_column.sql or v44__add_column.sql), so they would never run.
invalid_names="$(find "$MIGRATION_DIR" -type f -name '*.sql' -exec basename {} \; \
  | grep -vE '^(V[0-9]+([._][0-9]+)*|R)__.+\.sql$' | sort || true)"

if [[ -n "$invalid_names" ]]; then
  while IFS= read -r name; do
    echo "::error::Migration file Flyway will ignore: $name (expected V<version>__<description>.sql)"
  done <<< "$invalid_names"
  echo "Rename the file(s) above so Flyway picks them up." >&2
  exit 1
fi

# Flyway treats "_" and "." as the same separator and ignores leading zeros,
# so V1_1, V1.1 and V01.1 are all version 1.1. Emits "<version> <file name>".
list_versions() {
  find "$MIGRATION_DIR" -type f -name 'V*__*.sql' -exec basename {} \; \
    | sed -nE 's/^V([0-9]+([._][0-9]+)*)__.*$/\1 &/p' \
    | awk '{
        n = split($1, parts, /[._]/)
        while (n > 1 && parts[n] + 0 == 0) n--
        v = ""
        for (i = 1; i <= n; i++) if (parts[i] != "") v = v (v == "" ? "" : ".") (parts[i] + 0)
        print v, $2
      }' \
    | sort -t ' ' -k1,1V -k2
}

versions="$(list_versions)"
duplicate_versions="$(echo "$versions" | awk '{print $1}' | uniq -d)"

if [[ -n "$duplicate_versions" ]]; then
  while IFS= read -r version; do
    files="$(echo "$versions" | awk -v v="$version" '$1 == v {print $2}' | paste -sd ',' - | sed 's/,/, /g')"
    echo "::error::Duplicate Flyway version V$version: $files"
  done <<< "$duplicate_versions"
  echo "Renumber the new migration to the next free version." >&2
  exit 1
fi

echo "All $(echo "$versions" | grep -c .) migration versions are unique."

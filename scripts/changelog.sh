#!/bin/sh
# Prints user-facing notes from the commit messages in a git range, whole lines only,
# 500 characters at most, the limit of both F-Droid and Google Play.
#
#   sh scripts/changelog.sh v1.0.0..HEAD
#
set -e
for sha in $(git log --no-merges --format=%H "$1"); do
  case "$(git log -1 --format=%s "$sha")" in ci:*|docs:*) continue ;; esac
  git log -1 --format=%B "$sha" | grep -v '^- Bump version to ' || true
  echo
done | awk '
  done { next }
  NF == 0 { blank = 1; next }
  {
    separator = (total > 0 && blank) ? "\n" : ""
    if (total + length(separator) + length($0) + 1 > 500) { done = 1; next }
    printf "%s%s\n", separator, $0
    total += length(separator) + length($0) + 1
    blank = 0
  }'

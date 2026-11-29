#!/bin/sh
# Bumps versionName in app/build.gradle.kts and always raises versionCode by one,
# since Play rejects an upload whose code it has already seen.
#
#   sh scripts/bump.sh patch|minor|major    1.0.3 -> 1.0.4, 1.1.0, 2.0.0
#   sh scripts/bump.sh 1.4.0                set the name exactly
#
set -e
cd "$(dirname "$0")/.."

GRADLE=app/build.gradle.kts
CURRENT=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' $GRADLE | head -1)
CODE=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' $GRADLE | head -1)
PART=$1

case "$PART" in
  major|minor|patch)
    NEXT=$(CURRENT="$CURRENT" PART="$PART" awk 'BEGIN {
      split(ENVIRON["CURRENT"], v, ".")
      major = v[1] + 0; minor = v[2] + 0; patch = v[3] + 0
      if (ENVIRON["PART"] == "major") { major++; minor = 0; patch = 0 }
      else if (ENVIRON["PART"] == "minor") { minor++; patch = 0 }
      else { patch++ }
      printf "%d.%d.%d", major, minor, patch
    }')
    ;;
  [0-9]*)
    NEXT=$PART
    ;;
  *)
    echo "usage: sh scripts/bump.sh major|minor|patch|<version>" >&2
    echo "current version is $CURRENT ($CODE)" >&2
    exit 1
    ;;
esac

NEXT_CODE=$((CODE + 1))
sed -e "s/versionName = \"$CURRENT\"/versionName = \"$NEXT\"/" \
    -e "s/versionCode = $CODE\$/versionCode = $NEXT_CODE/" $GRADLE > $GRADLE.tmp
mv $GRADLE.tmp $GRADLE
echo "$CURRENT ($CODE) -> $NEXT ($NEXT_CODE)"

CHANGELOG=fastlane/metadata/android/en-US/changelogs/$NEXT_CODE.txt
LAST_TAG=$(git describe --tags --abbrev=0 2>/dev/null || true)
mkdir -p "$(dirname "$CHANGELOG")"
for sha in $(git log --no-merges --format=%H ${LAST_TAG:+"$LAST_TAG"..}HEAD); do
  case "$(git log -1 --format=%s "$sha")" in ci:*|docs:*) continue ;; esac
  git log -1 --format=%B "$sha" | grep -v '^- Bump version to ' || true
  echo
done | awk '
  NF == 0 { blank = 1; next }
  {
    separator = (total > 0 && blank) ? "\n" : ""
    if (total + length(separator) + length($0) + 1 > 500) exit
    printf "%s%s\n", separator, $0
    total += length(separator) + length($0) + 1
    blank = 0
  }' > "$CHANGELOG"
if [ -s "$CHANGELOG" ]; then
  echo "wrote $CHANGELOG from the commits since ${LAST_TAG:-the first commit}, review it"
else
  echo "created an empty $CHANGELOG, write what changed (500 characters at most) before tagging"
fi

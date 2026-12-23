#!/usr/bin/env bash
# Prints "run=<id>" when the device tests already passed for the app code that is checked out,
# and "run=" when they did not. Only files that never reach the app may differ.
set -euo pipefail
REPO="${GITHUB_REPOSITORY:-$(gh repo view --json nameWithOwner --jq .nameWithOwner)}"
found=""
while read -r id sha; do
  git cat-file -e "$sha^{commit}" 2>/dev/null || continue
  # The last release's version number is not app code either (-I skips those lines).
  if [ -z "$(git diff -I '^ *version(Code|Name) = ' "$sha" HEAD -- . ':!.github' ':!docs' ':!*.md' ':!scripts/find-passed-regression.sh')" ]; then
    found="$id"
    echo "Run $id already passed for this code ($sha)" >&2
    break
  fi
done < <(gh api "repos/$REPO/actions/workflows/android-regression.yml/runs?status=success&per_page=30" \
  --jq '.workflow_runs[] | select(.display_title == "Android Attachment Regression") | "\(.id) \(.head_sha)"')
[ -n "$found" ] || echo "No passed run for this code: the device tests run now" >&2
echo "run=$found"

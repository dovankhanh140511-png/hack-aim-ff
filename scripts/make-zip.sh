#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-0.1.0}"
OUT_DIR="${2:-dist}"
cd "$(dirname "$0")/.."

if [[ -n "$(git status --porcelain)" ]]; then
    echo "Có thay đổi chưa commit. Commit hoặc stash trước khi zip:"
    git status --short
    exit 1
fi

mkdir -p "$OUT_DIR"
ZIP="$OUT_DIR/FFAimAssist-${VERSION}-source.zip"
rm -f "$ZIP"

git archive --format=zip --prefix="FFAimAssist-${VERSION}/" HEAD -o "$ZIP"

SIZE=$(du -h "$ZIP" | cut -f1)
echo "Created: $ZIP  ($SIZE)"

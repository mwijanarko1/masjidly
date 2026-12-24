#!/bin/bash
set -euo pipefail

test_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
repo_root=$(cd -- "$test_dir/../.." && pwd)
build_dir=$(mktemp -d "${TMPDIR:-/tmp}/masjidly-home-widget.XXXXXX")
trap 'rm -f -- "$build_dir/home-page-widget-tests"; rmdir -- "$build_dir"' EXIT

swiftc \
    "$repo_root/MasjidlyWidgets/MasjidlyWidgetData.swift" \
    "$repo_root/MasjidlyWidgets/HomePageWidgetModel.swift" \
    "$test_dir/main.swift" \
    -o "$build_dir/home-page-widget-tests"

TZ=UTC "$build_dir/home-page-widget-tests"

#!/usr/bin/env bash
# Checks that each sloplint archive of the Dockerfile was built by the release workflow of gosuda/sloplint.
# Renovate writes a new version and its checksum, and it does not check where the archive comes from.
#
# Usage: scripts/sloplint/verify-attestation.sh
# It needs gh with a token, for example GH_TOKEN.
set -euo pipefail

dockerfile="$(dirname "$0")/Dockerfile"
download=$(mktemp -d)
trap 'rm -rf "$download"' EXIT

archives=$(awk '
    /^ARG SLOPLINT_[A-Z0-9_]+_VERSION=/ {
        split($2, arg, "=")
        arch = tolower(arg[1])
        sub(/^sloplint_/, "", arch)
        sub(/_version$/, "", arch)
        version = arg[2]
    }
    match($0, /--checksum=sha256:[a-f0-9]+/) {
        print arch, version, substr($0, RSTART + 18, RLENGTH - 18)
    }
' "$dockerfile")

if [ "$(wc -l <<<"$archives")" -ne 2 ]; then
    printf 'expected two archives in %s, found:\n%s\n' "$dockerfile" "$archives" >&2
    exit 1
fi

while read -r arch version checksum; do
    archive="sloplint-$version-$arch-unknown-linux-gnu.tar.gz"
    curl --fail --silent --show-error --location --output "$download/$archive" \
        "https://github.com/gosuda/sloplint/releases/download/$version/$archive"
    shasum -a 256 --check --quiet <<<"$checksum  $download/$archive"
    gh attestation verify "$download/$archive" --repo gosuda/sloplint >/dev/null
    echo "verified $archive"
done <<<"$archives"

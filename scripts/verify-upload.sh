#!/usr/bin/env bash
# Verify an AAB against a trusted public upload certificate from Play Console.
set -euo pipefail
source "$(dirname "$0")/env.sh"
if [[ $# != 2 ]]; then
    echo "Usage: bash scripts/verify-upload.sh bundle.aab trusted-upload.der" >&2
    exit 2
fi
stage=$(mktemp -d)
trap 'rm -rf "$stage"' EXIT
# This temporary trust store contains only the supplied public certificate.
keytool -importcert -noprompt -alias upload -file "$2" \
    -keystore "$stage/trust.p12" -storetype PKCS12 -storepass changeit
# JDK 17 can exit successfully for a completely unsigned archive, even with
# -strict. Require an affirmative verification result as well as a zero exit.
jarsigner -J-Duser.language=en -J-Duser.country=US -verify -strict \
    -keystore "$stage/trust.p12" -storepass changeit "$1" upload | tee "$stage/result"
grep -Fxq 'jar verified.' "$stage/result"

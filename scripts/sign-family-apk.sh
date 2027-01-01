#!/usr/bin/env bash
# Run in your own Terminal: apksigner prompts for the keystore password there.
set -euo pipefail
source "$(dirname "$0")/env.sh"
candidate=${1:?Usage: bash scripts/sign-family-apk.sh CANDIDATE_DIR --previous-code N}
shift
# Public fingerprint supplied from the registered console key on 1 January 2027.
exec python3 "$SHAKE_ROOT/scripts/family-apk.py" sign "$candidate" \
  --keystore "$HOME/.shake-lab-signing/family-release.p12" \
  --cert-sha256 '1F:59:73:72:05:B8:3B:D7:70:67:71:26:0F:71:47:4C:6D:68:EB:13:66:AF:D4:47:50:07:6C:76:8B:11:E0:59' \
  "$@"

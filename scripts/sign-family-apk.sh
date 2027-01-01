#!/usr/bin/env bash
# Run in your own Terminal: apksigner prompts for the keystore password there.
set -euo pipefail
source "$(dirname "$0")/env.sh"
candidate=${1:?Usage: bash scripts/sign-family-apk.sh CANDIDATE_DIR --previous-code N}
shift
exec python3 "$SHAKE_ROOT/scripts/family-apk.py" sign "$candidate" \
  --keystore "$HOME/.shake-lab-signing/family-release.p12" \
  "$@"

#!/usr/bin/env python3
"""Check the packaged release manifest without needing a signing key."""
import argparse
import json
from pathlib import Path
import subprocess
from apk import PLAY_ID, RELEASE_ID, release_manifest

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk", type=Path)
parser.add_argument("--channel", choices=["family", "play"], default="family")
args = parser.parse_args()
try:
    print(json.dumps(release_manifest(args.apk, RELEASE_ID if args.channel == "family" else PLAY_ID), indent=2))
except (ValueError, OSError, subprocess.SubprocessError) as error:
    parser.exit(1, f"Release manifest rejected: {error}\n")

#!/usr/bin/env python3
"""Check the packaged release manifest without needing a signing key."""
import argparse
import json
from pathlib import Path
import subprocess
from apk import release_manifest

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk", type=Path)
args = parser.parse_args()
try:
    print(json.dumps(release_manifest(args.apk), indent=2))
except (ValueError, OSError, subprocess.SubprocessError) as error:
    parser.exit(1, f"Release manifest rejected: {error}\n")

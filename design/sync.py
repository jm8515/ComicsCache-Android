#!/usr/bin/env python3
"""Copies the ComiDex colours (tokens.json) from the main ComicsCache repository into this one.

    python3 design/sync.py            update design/tokens.json from the main repository
    python3 design/sync.py --check    only say whether it differs (exit 1 if so)

Don't edit tokens.json here: the design system lives in the main repository, under src/design-system/.
"""
import pathlib
import sys
import urllib.request

URL = "https://raw.githubusercontent.com/jm8515/ComicsCache/main/src/design-system/tokens.json"
HERE = pathlib.Path(__file__).resolve().parent / "tokens.json"

latest = urllib.request.urlopen(URL, timeout=30).read()
if HERE.read_bytes() == latest:
    print("design/tokens.json is up to date.")
elif "--check" in sys.argv[1:]:
    print("design/tokens.json differs from the main repository; run python3 design/sync.py")
    sys.exit(1)
else:
    HERE.write_bytes(latest)
    print("Updated design/tokens.json.")

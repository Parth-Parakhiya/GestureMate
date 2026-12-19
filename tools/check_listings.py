#!/usr/bin/env python3
"""Check Play store listing files in store/listings/ against Play's length limits."""
import sys
from pathlib import Path

LOCALES = ["en-US", "de-DE", "es-ES", "fr-FR", "hi-IN", "ja-JP", "pt-BR"]
LIMITS = {"title": 30, "short_description": 80, "full_description": 4000}
ROOT = Path(__file__).resolve().parent.parent / "store" / "listings"


def main() -> int:
    bad = False
    for loc in LOCALES:
        for name, limit in LIMITS.items():
            path = ROOT / loc / (name + ".txt")
            if not path.is_file():
                print(f"{loc}/{name}.txt: MISSING")
                bad = True
                continue
            n = len(path.read_text(encoding="utf-8").strip())
            flag = "OK" if n <= limit else "OVER"
            bad |= n > limit
            print(f"{loc}/{name}.txt: {n}/{limit} {flag}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())

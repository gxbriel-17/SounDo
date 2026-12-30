"""Check Android source text for invalid UTF-8 and common mojibake."""

import argparse
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "app" / "src" / "main"

# UTF-8 Cyrillic decoded as Windows-1251, and common Latin-1 corruption.
BAD = re.compile(
    r"(?:\u0420[\u0080-\u00bf\u0400-\u040f\u0450-\u045f\u2010-\u203f\u20ac]"
    r"|\u0421[\u0080-\u00bf\u0400-\u040f\u0450-\u045f\u2010-\u203f\u20ac]){2,}"
    r"|\u0432\u0402[\u2010-\u203f\u00a0-\u00ff]"
    r"|[\u00c3\u00c2][\u0080-\u00bf]|\ufffd"
)
# Ignore Kotlin comments and character literals while checking string literals.
KOTLIN_TOKEN = re.compile(
    r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\\r\n])*"|\'(?:\\.|[^\'\\\r\n])*\'',
    re.DOTALL,
)
XML_COMMENT = re.compile(r"<!--.*?-->", re.DOTALL)


def violations(path: Path, content: str):
    if path.suffix in {".kt", ".java"}:
        spans = ((m.start(), m.group()) for m in KOTLIN_TOKEN.finditer(content)
                 if m.group().startswith('"'))
    else:
        spans = ((0, XML_COMMENT.sub(lambda m: "\n" * m.group().count("\n"), content)),)
    for offset, value in spans:
        for match in BAD.finditer(value):
            line = content.count("\n", 0, offset + match.start()) + 1
            yield line


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        assert list(violations(Path("a.kt"), '"\u0420\u00b0\u0420\u00b1"'))
        assert not list(violations(Path("a.kt"), '// \u0420\u00b0\u0420\u00b1\n"\u041c\u0443\u0437\u044b\u043a\u0430"'))
        assert list(violations(Path("a.xml"), "<string>\ufffd</string>"))
        return 0
    errors = []
    for path in sorted(SOURCE.rglob("*")):
        if path.suffix not in {".kt", ".java", ".xml"} or not path.is_file():
            continue
        try:
            content = path.read_text(encoding="utf-8")
        except UnicodeDecodeError as exc:
            errors.append(f"{path.relative_to(ROOT)}: invalid UTF-8 at byte {exc.start}")
            continue
        errors.extend(f"{path.relative_to(ROOT)}:{line}: suspicious encoding"
                      for line in sorted(set(violations(path, content))))
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print("Android text encoding check passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())

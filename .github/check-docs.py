"""Check local Markdown links and images against tracked paths, including case."""
from pathlib import Path
import posixpath
import re
import subprocess
import sys
from urllib.parse import unquote, urlsplit

root = Path(__file__).resolve().parents[1]
files = set(subprocess.check_output(["git", "ls-files", "-z"], cwd=root)
            .decode().rstrip("\0").split("\0"))
targets = files | {parent.as_posix() for name in files for parent in Path(name).parents}
references = re.compile(r'\]\(([^)\s]+)\)|(?:src|href)="([^"]+)"')
errors = []
count = 0
for filename in sorted(files):
    if not filename.endswith(".md"):
        continue
    page = Path(filename)
    for number, line in enumerate((root / page).read_text(encoding="utf-8").splitlines(), 1):
        for match in references.finditer(line):
            url = urlsplit(match[1] or match[2])
            if url.scheme or url.netloc or not url.path:
                continue
            count += 1
            destination = posixpath.normpath(posixpath.join(page.parent.as_posix(), unquote(url.path)))
            if destination not in targets:
                errors.append(f"{page}:{number} missing tracked target {destination}")
if errors:
    sys.exit("\n".join(errors))
print(f"Checked {count} local documentation links and images.")

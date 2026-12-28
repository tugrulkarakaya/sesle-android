"""Check the Git index before building. Never print file contents or credentials."""

import hashlib
from pathlib import PurePosixPath
import re
import subprocess
import sys

# Gradle 8.13. Verify the JAR and ZIP with services.gradle.org before updating.
# Normalize CRLF only for the reviewed text files, never for the JAR.
WRAPPER = {
    "android/gradle/wrapper/gradle-wrapper.jar": "81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f",
    "android/gradle/wrapper/gradle-wrapper.properties": "2162a5ea7d90940947d72f6792e9c5300cb2484991247484ad738b5cff19c798",
    "android/gradlew": "734b3879d3501dce471cf0522d3bcbafe76873d9fc5129345b67fb43bd15e933",
    "android/gradlew.bat": "2209f919a22528af59a2af2ad97e8d056cca18e39f7d87aa3fd549a73b180150",
}
PRIVATE_FILE = re.compile(
    r"(?:\.env|\.dev\.vars)(?:\..*)?|(?:signing|key|keystore|local|telemetry|secrets)\.properties"
    r"|(?:credentials|service-account.*|google-services)\.json"
    r"|Local\.xcconfig|.+\.(?:ipa|mobileprovision|cer|pem|p8|p12|pfx|key|jks|keystore|apk|aab|apks|wav|m4a|mp3|ogg|flac)",
    re.I,
)
TOKEN = re.compile(
    rb"-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----"
    rb"|\bphc_[a-zA-Z0-9_-]{16,}|\b[0-9a-f]{32}@o[0-9]+\.ingest(?:\.[a-z]+)?\.sentry\.io/"
    rb"|\b(?:gsk_|sk[-_]|gh[pousr]_|github_pat_)[a-zA-Z0-9_-]{28,}"
    rb"|\b(?:AIza[a-zA-Z0-9_-]{35}|AQ\.[a-zA-Z0-9_.-]{32,})"
    rb"|\b(?:SESLE_TOKEN|(?:GROQ|ANTHROPIC|OPENAI|OPENROUTER|GEMINI|ELEVENLABS)(?:_API)?_KEY|CLOUDFLARE_API_TOKEN|storePassword|keyPassword)"
    rb"""["']?\s*[:=]\s*["']?[a-zA-Z0-9_.-]{16,}""",
    re.I,
)


def git(*args):
    return subprocess.check_output(["git", *args])


def main():
    missing = set(WRAPPER)
    failed = False
    for entry in git("ls-files", "-s", "-z").split(b"\0"):
        if not entry:
            continue
        meta, path = entry.split(b"\t", 1)
        mode, oid, _ = meta.split()
        name = path.decode("utf-8", errors="replace")
        base = PurePosixPath(name).name
        if mode not in (b"100644", b"100755"):
            print(f"Unexpected file type {name!r}", file=sys.stderr)
            failed = True
            continue
        if PRIVATE_FILE.fullmatch(base) and base not in (".env.example", ".dev.vars.example"):
            print(f"Remove this private file from the Git index {name!r}", file=sys.stderr)
            failed = True
            continue
        data = git("cat-file", "blob", oid.decode("ascii"))
        if name in WRAPPER:
            if not name.endswith(".jar"):
                data = data.replace(b"\r\n", b"\n")
            if hashlib.sha256(data).hexdigest() != WRAPPER[name]:
                print(f"Gradle Wrapper checksum mismatch {name!r}", file=sys.stderr)
                failed = True
            missing.discard(name)
        if TOKEN.search(data):
            print(f"Possible secret detected in {name!r}", file=sys.stderr)
            failed = True
    if missing:
        print("Missing Gradle Wrapper files", sorted(missing), file=sys.stderr)
    return int(failed or bool(missing))


if __name__ == "__main__":
    sys.exit(main())

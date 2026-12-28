"""Fail CI when a localized Android message or format argument is missing."""

from pathlib import Path
import re
import xml.etree.ElementTree as ET

res = Path(__file__).resolve().parents[1] / "android/app/src/main/res"
formats = re.compile(r"%\d+\$[-+0-9.]*[dfs]")


def messages(folder):
    result = {}
    for path in folder.glob("*.xml"):
        for value in ET.parse(path).getroot():
            if value.tag not in {"string", "plurals"} or value.get("translatable") == "false":
                continue
            key = value.get("name")
            parts = [value] if value.tag == "string" else list(value)
            if not parts or any(not (part.text or "").strip() for part in parts):
                raise ValueError(f"{path} empty value for {key}")
            if key in result:
                raise ValueError(f"{path} duplicate {key}")
            result[key] = (value.tag, {tuple(sorted(formats.findall(part.text))) for part in parts})
    return result


reference = messages(res / "values")
locales = ET.parse(res / "xml/languages.xml").getroot()
for locale in locales:
    code = locale.get("{http://schemas.android.com/apk/res/android}name")
    local = messages(res / ("values" if code == "en" else "values-" + code))
    errors = sorted(k for k in reference.keys() | local.keys() if reference.get(k) != local.get(k))
    if errors:
        raise SystemExit(f"{code} missing, extra or incompatible resources {errors}")
    print(f"{code} verified {len(local)} resources")

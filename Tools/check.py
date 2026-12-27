#!/usr/bin/env python3
"""Sanity checks which can run without installing a signing identity or the Apple SDK."""
import json
import os
import plistlib
import re
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

os.chdir(Path(__file__).resolve().parents[1])
languages = ['en', 'tr', 'es', 'de', 'fr', 'pt']
pbx = Path('Sesle.xcodeproj/project.pbxproj')
project = pbx.read_text()
assert project.count('isa = PBXNativeTarget;') == 4
assert project.count('productName = SesleTelemetry;') == 1
for area in ('Keyboard', 'Live', 'Shared'):
    assert all('SesleTelemetry' not in path.read_text() for path in Path(area).glob('*.swift'))
for key in ('PBXCopyFilesBuildPhase', 'SesleCore', 'XCLocalSwiftPackageReference', 'SESLE_APP'):
    assert key in project
for target in ('App', 'Keyboard', 'Live', 'Shared', 'UITests'):
    for source in Path(target).glob('*.swift'):
        assert '"'+str(source)+'"' in project, f'Add {source} with python3 Tools/project.py'
for target in ('App', 'Keyboard', 'Live'):
    plist = plistlib.loads(Path(target, 'Info.plist').read_bytes())
    assert ('NSMicrophoneUsageDescription' in plist) == (target == 'App')
    assert ('UIBackgroundModes' in plist) == (target == 'App')
    manifest = plistlib.loads(Path(target,'PrivacyInfo.xcprivacy').read_bytes())
    assert not manifest['NSPrivacyTracking']
    if target != 'Live':
        entitlement = plistlib.loads(Path(target, target+'.entitlements').read_bytes())
        assert entitlement['keychain-access-groups'][0] == '$(AppIdentifierPrefix)$(PRODUCT_BUNDLE_IDENTIFIER)'
        assert entitlement['keychain-access-groups'][1] == '$(AppIdentifierPrefix)$(SESLE_BUNDLE_ID).transfer'
        assert entitlement['com.apple.security.application-groups'] == ['$(SESLE_GROUP)']
ET.parse('Sesle.xcodeproj/xcshareddata/xcschemes/Sesle.xcscheme')
icon = Path('App/Assets.xcassets/AppIcon.appiconset/AppIcon.png').read_bytes()
assert icon[:8] == b'\x89PNG\r\n\x1a\n'
assert int.from_bytes(icon[16:20], 'big') == int.from_bytes(icon[20:24], 'big') == 1024 and icon[25] == 2
for path in Path('App/Assets.xcassets').rglob('Contents.json'):
    for image in json.loads(path.read_text()).get('images', []):
        assert (path.parent / image['filename']).is_file()


def table(path):
    rows = {}
    for line in path.read_text().splitlines():
        if not line.strip(): continue
        pair = re.fullmatch(r'("(?:[^"\\]|\\.)*")\s*=\s*("(?:[^"\\]|\\.)*");',line)
        assert pair, (path,line)
        key, value = map(json.loads, pair.groups())
        assert value.strip() and key not in rows, (path,key)
        rows[key] = value
    return rows


for area, name in [('App', 'Localizable'), ('App', 'InfoPlist'), ('Keyboard','Keyboard')]:
    reference = table(Path(area, 'en.lproj', name+'.strings'))
    for language in languages:
        path = Path(area, language+'.lproj', name+'.strings')
        assert str(path) in project, path
        found = table(path)
        assert found.keys() == reference.keys(), (path,found.keys() ^ reference.keys())
    print(f'{area}/{name}: {len(reference)} keys in {len(languages)} languages')
    if name == 'Localizable':
        for path in Path('App').glob('*.swift'):
            strings = set(re.findall(r'\bt\("([^"]+)"',path.read_text()))
            assert strings <= reference.keys(), (path, strings - reference.keys())
keyboard = '\n'.join(f.read_text() for f in Path('Keyboard').glob('*.swift'))
for symbol in ('URLSession','UIApplication.shared','UIPasteboard','AVAudio','documentContextBeforeInput',
               'documentContextAfterInput','textDocumentProxy.selectedText', 'SpeechClient('):
    assert symbol not in keyboard, symbol
assert 'handleInputModeList' in keyboard and 'advanceToNextInputMode' in keyboard
for path in [*Path('docs').glob('*.md'), *Path('.').glob('*.md')]:
    for url in re.findall(r'\]\(([^)]+)\)', path.read_text()):
        if url.startswith(('https://','#','mailto:')): continue
        assert (path.parent / url.partition('#')[0]).exists(), (path,url)
print('Project, icon, localization, keyboard boundaries and documentation passed.')

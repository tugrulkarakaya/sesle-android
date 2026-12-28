"""Validate the shared catalog and verify its signature. Signing is an explicit offline step."""
import argparse
import base64
from datetime import date
import json
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parent
source = root / 'v1/models.json'
manifest = root / 'v1/manifest.json'
public = root / 'public-key.txt'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def distinct(pairs):
    require(len(pairs) == len(dict(pairs)), 'duplicate field')
    return dict(pairs)


def ranges(value):
    require(value and set(value) <= {'android', 'ios'}, 'unknown platform')
    for bounds in value.values():
        require(set(bounds) <= {'min', 'max'} and 'min' in bounds and
                all(type(v) is int for v in bounds.values()) and
                1 <= bounds['min'] <= bounds.get('max', 2147483647) <= 2147483647, 'bad build range')


def rate(pair):
    require(len(pair) == 2 and all(type(x) in (float, int) and 0 <= x <= 10000 for x in pair), 'bad price')


def validate(raw):
    data = json.loads(raw, object_pairs_hook=distinct)
    require(set(data) == {'schema', 'revision', 'builds', 'ratesDate', 'openRouterWriters', 'audioUSDPerHour'},
            'unexpected schema')
    require(data['schema'] == 1 and type(data['revision']) is int and 1 <= data['revision'] <= 2147483647,
            'invalid version')
    ranges(data['builds'])
    require(date.fromisoformat(data['ratesDate']).isoformat() == data['ratesDate'], 'bad date')
    seen = set()
    require(1 <= len(data['openRouterWriters']) <= 64, 'invalid model count')
    for item in data['openRouterWriters']:
        require(set(item) <= {'id', 'capability', 'builds', 'usdPerMillion'}, 'unknown field')
        name = item['id']
        require(name not in seen and len(name) <= 128 and '..' not in name and
                re.fullmatch(r'[a-zA-Z0-9][a-zA-Z0-9_.-]*/[a-zA-Z0-9][a-zA-Z0-9_.-]*(?::free)?', name),
                'invalid model ID')
        require(item['capability'] == 'chat-v1', 'unsupported adapter')
        if 'builds' in item:
            ranges(item['builds'])
        if 'usdPerMillion' in item:
            rate(item['usdPerMillion'])
        seen.add(name)
    for name, pair in data['audioUSDPerHour'].items():
        require(re.fullmatch(r'(Groq|OpenRouter|OpenAI|Cloudflare)/[A-Za-z0-9_./-]{1,128}', name), 'bad audio ID')
        rate(pair)
        require(pair[0] <= pair[1], 'inverted rate')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sign', type=Path, help='path to a private P-256 key outside the checkout')
    args = parser.parse_args()
    raw = source.read_bytes()
    validate(raw)
    if args.sign:
        require(root.parent not in args.sign.resolve().parents, 'keep the signing key outside the checkout')
        signature = subprocess.check_output(['openssl', 'dgst', '-sha256', '-sign', args.sign, source])
        envelope = json.dumps({'payload': base64.b64encode(raw).decode(),
                               'signature': base64.b64encode(signature).decode()}, indent=2).encode() + b'\n'
    else:
        envelope = manifest.read_bytes()
    require(len(envelope) <= 65536, 'catalog too large')
    signed = json.loads(envelope, object_pairs_hook=distinct)
    require(base64.b64decode(signed['payload'], validate=True) == raw, 'unsigned edits')
    with TemporaryDirectory() as folder:
        path = Path(folder) / 'signature'
        path.write_bytes(base64.b64decode(signed['signature'], validate=True))
        subprocess.run(['openssl', 'dgst', '-sha256', '-verify', public, '-signature', path, source], check=True)
    if args.sign:
        manifest.write_bytes(envelope)


if __name__ == '__main__':
    main()

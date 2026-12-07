#!/usr/bin/env python3
"""Set one version everywhere before a release.

Usage:  python3 tools/bump.py 8.0 96
Updates app/build.gradle (versionName/versionCode), the Windows app version
(desktop/src-tauri/tauri.conf.json and Cargo.toml), and the web/iPhone cache name
in web/sw.js, then checks that the Android and web copies of the app are identical.
"""
import json, re, sys, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
if len(sys.argv) != 3:
    sys.exit(__doc__)
name, code = sys.argv[1], int(sys.argv[2])
full = name if name.count('.') == 2 else name + '.0'
g = root / 'app/build.gradle'; s = g.read_text()
old = int(re.search(r'versionCode (\d+)', s).group(1))
if code <= old:
    sys.exit(f'versionCode must be greater than {old}')
s = re.sub(r'versionCode \d+', f'versionCode {code}', s)
s = re.sub(r'versionName "[^"]*"', f'versionName "{name}"', s); g.write_text(s)
t = root / 'desktop/src-tauri/tauri.conf.json'; s = t.read_text()
s = re.sub(r'"version": "[^"]*"', f'"version": "{full}"', s, count=1); t.write_text(s)
c = root / 'desktop/src-tauri/Cargo.toml'; s = c.read_text()
s = re.sub(r'(?m)^version = "[^"]*"', f'version = "{full}"', s, count=1); c.write_text(s)
w = root / 'web/sw.js'; s = w.read_text()
m = re.search(r"masarif-v(\d+)", s); n = int(m.group(1)) + 1
w.write_text(s.replace(m.group(0), f'masarif-v{n}'))
a = (root / 'app/src/main/assets/index.html').read_bytes(); b = (root / 'web/index.html').read_bytes()
if a != b:
    sys.exit('app/src/main/assets/index.html and web/index.html differ: copy the same build to both')
if b'const GENERIC=true;' not in b:
    sys.exit('index.html is not the release build (GENERIC must be true)')
print(f'version {name} ({code}), Windows {full}, web cache masarif-v{n}: ok')

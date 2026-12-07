"""Writes the updater manifest (latest.json) the Windows app reads to find and verify a new version."""
import json, sys, datetime

sig_path, run, out = sys.argv[1], sys.argv[2], sys.argv[3]
conf = json.load(open('desktop/src-tauri/tauri.conf.json', encoding='utf-8'))
notes = open('RELEASE_NOTES.md', encoding='utf-8').read().strip()
data = json.dumps({
    'version': conf['version'],
    'notes': notes,
    'pub_date': datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ'),
    'platforms': {'windows-x86_64': {
        'signature': open(sig_path, encoding='utf-8').read().strip(),
        'url': f'https://github.com/eslamelfayoumy94-design/masarif/releases/download/v{run}/Masarif-Setup.exe',
    }},
}, ensure_ascii=False, indent=1)
open(out, 'w', encoding='utf-8').write(data + '\n')

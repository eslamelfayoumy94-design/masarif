"""Release text: the versions the apps compare against, then the Arabic change notes they show."""
import json, re

desk = json.load(open('desktop/src-tauri/tauri.conf.json', encoding='utf-8'))['version']
import os
andr = re.search(r'versionName\s+"([^"]+)"', open('app/build.gradle', encoding='utf-8').read()).group(1)
# test pre-releases carry the test app's own version (base.run_number)
if os.environ.get('MASARIF_TEST') == '1':
    andr = f"{andr}.{os.environ.get('GITHUB_RUN_NUMBER', '0')}"
notes = open('RELEASE_NOTES.md', encoding='utf-8').read().strip()
print(f'desktop={desk}\nandroid={andr}\nnotes:\n{notes}')

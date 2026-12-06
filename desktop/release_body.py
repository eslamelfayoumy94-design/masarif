"""Release text: the versions the apps compare against, then the Arabic change notes they show."""
import json, re

desk = json.load(open('desktop/src-tauri/tauri.conf.json', encoding='utf-8'))['version']
andr = re.search(r'versionName\s+"([^"]+)"', open('app/build.gradle', encoding='utf-8').read()).group(1)
notes = open('RELEASE_NOTES.md', encoding='utf-8').read().strip()
print(f'desktop={desk}\nandroid={andr}\nnotes:\n{notes}')

# Masarif (مصاريفي) — instructions for Claude

Masarif is a personal expense app owned by Eslam Elfayoumy. Two people work on it,
each with their own Claude account:

- **Eslam** (owner, repository admin).
- **The partner** (collaborator), GitHub user `anawentawhwa-maker`.

Talk to the person in **Egyptian Arabic**, right to left, unless they ask otherwise.

## Repository layout

| Path | What it is |
|---|---|
| `web/index.html` | The whole app (one HTML/JS file). Almost every change happens here. |
| `app/src/main/assets/index.html` | Android copy. Must be byte-identical to `web/index.html`. |
| `app/src/main/java/com/masarif/app/` | Android WebView shell (rarely changed). |
| `desktop/` | Windows (Tauri) app. |
| `web/sw.js` | Web/iPhone service worker; its cache name is bumped by `tools/bump.py`. |
| `tools/bump.py` | Sets the version everywhere: `python3 tools/bump.py <name> <code>`. |
| `RELEASE_NOTES.md` | Arabic notes for the next release (replaced each release). |
| `CHANGELOG.md` | Arabic history of every release, newest first. |
| `.github/workflows/` | CI. Do not edit without Eslam's agreement. |

`web/index.html` must always contain `const GENERIC=true;`. Never commit
`GENERIC=false` (that is Eslam's private local build).

## Branches and rules (enforced on GitHub by rulesets)

- `main` — releases are built from it. Changes reach it **only through a pull request**.
  No approval is required: the author merges their own PR.
- `partner/dev` (or any `partner/**` branch) — the only branches the partner can push to.
- `backup/before-collab-10.27` — frozen backup of release 10.27. Never touch it.
- Every other branch is admin-only.
- Force pushes and branch deletion are blocked.

## Workflow for every change

1. **Sync first.** `git fetch origin && git checkout partner/dev && git merge origin/main`
   (Eslam's sessions use an `eslam/...` branch or push directly as admin.)
2. **Propose before building.** For any visible change, describe it and show a mockup
   (render HTML to PNG and send it). Wait until the person says «نفذ».
3. **Edit** `web/index.html`, then copy it: `cp web/index.html app/src/main/assets/index.html`.
4. **Test.**
   - Syntax-check every `<script>` block, for example by extracting it and running
     `node -e "new Function(require('fs').readFileSync('s.js','utf8'))"`.
   - Open the page in headless Chrome (Playwright), go through the screens you changed,
     and confirm there are no console errors.
   - Pushing the branch runs a test build ("Build APK"). On any branch other than `main` it builds
     a **separate test app** («مصاريفي تجريبي», package `com.masarif.app.test`) as the run artifact
     `masarif-test-apk`. It installs next to the real app, starts empty, has sync and in-app updates
     turned off, and shows an orange "test version" bar. To test with real numbers, open a backup
     from the real app inside it. Never ask anyone to install a branch build over the real app.
5. **Push the branch** and tell the person what changed.

## Releasing (last step, right before merging)

1. Merge `origin/main` into the branch again (someone may have released meanwhile).
2. Read the current `versionCode` and `versionName` in `app/build.gradle`. Bump the
   second number of the name and add 1 to the code, for example after `10.27` / `161`:
   `python3 tools/bump.py 10.28 162`
3. Write `RELEASE_NOTES.md` in Arabic (short, numbered list of what changed).
4. Add the same entry at the top of `CHANGELOG.md`, with the date.
5. Commit, push, open a PR into `main` with an Arabic description, and **squash-merge** it.
6. The merge runs "Build APK" on `main`, which publishes release `v<run number>` as latest
   (Android full + lite, Windows), and "Publish iPhone web app" (only when `web/**` changed).
7. **Verify** when the run finishes: download `masarif.apk` from the latest release and run
   `unzip -p masarif.apk assets/index.html | cmp - web/index.html`.
   Use `gh api -H "Accept: application/octet-stream" repos/eslamelfayoumy94-design/masarif/releases/assets/<id>`
   to download assets.
8. Send the person the version, what changed, and the three links:

```
https://github.com/eslamelfayoumy94-design/masarif/releases/latest/download/masarif.apk
https://github.com/eslamelfayoumy94-design/masarif/releases/latest/download/masarif-lite.apk
https://github.com/eslamelfayoumy94-design/masarif/releases/latest/download/Masarif-Setup.exe
```

Never bump the version in the middle of work, and bump it only once per release.

## Commits that should not release

Any push to `main` builds a release. For docs-only or housekeeping commits to `main`,
put `[skip ci]` in the commit message so no release is published.

## Conflicts

If a PR shows conflicts, do not resolve them in the GitHub web editor. Merge `origin/main`
into the branch locally, keep both sides' intent, re-test, push, and explain what changed.

## When something goes wrong

- **A build stays "queued" for a long time:** that is GitHub's runner queue, not the app.
  Cancel and re-run once; if it is still stuck, tell the person.
- **A release broke something:** open a PR that reverts the change and tell Eslam at once.
- **Going back to 10.27:** Eslam's decision only. The code is on `backup/before-collab-10.27`
  and the files are on release `v187`.

## Coordination

- Agree with Eslam on which part of the app you are changing before you start
  (GitHub Issues work well: one owner per issue).
- Changes to how amounts are calculated, or to the home screen, need Eslam's agreement
  first, because the app holds his real data.

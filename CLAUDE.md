# Masarif (مصاريفي) — instructions for Claude

Masarif is a personal expense app owned by Eslam Elfayoumy. Two people work on it,
each with their own Claude account:

- **Eslam** (owner, repository admin).
- **The partner, AbdAlrahman** (collaborator), GitHub user `anawentawhwa-maker`, branch `partner/AbdAlrahman`.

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
  No approval is required: the author merges their own PR. The PR cannot be merged until the
  test build has finished: the checks `build` and `test-release` must pass on its last commit.
  So push the branch, wait for the test update to be published, test it, then merge.
- `partner/AbdAlrahman` — the partner's branch (AbdAlrahman). Any `partner/**` branch is the only kind the partner can push to.
- `backup/before-collab-10.27` — frozen backup of release 10.27. Never touch it.
- Every other branch is admin-only.
- Force pushes and branch deletion are blocked.

## Workflow for every change (always in this order)

Every change is made on a branch first. Know which branch you work on before you touch anything:

| Account | Branch |
|---|---|
| Eslam's Claude | `eslam/<short-change-name>`, a new branch from `main` for each change |
| The partner's Claude (AbdAlrahman) | `partner/AbdAlrahman` |

1. **Sync first.** Fetch, check out your branch, and merge `origin/main` into it.
   Say in your first reply which branch you are on.
2. **Propose before building.** For any visible change, describe it and show a mockup
   (render HTML to PNG and send it). Wait until the person says «نفذ».
3. **Edit** `web/index.html`, then copy it: `cp web/index.html app/src/main/assets/index.html`.
   You may describe the in-progress change in `RELEASE_NOTES.md` (Arabic) so the test update
   shows it, but **do not bump the version** on the branch.
4. **Test locally.**
   - Syntax-check every `<script>` block, for example by extracting it and running
     `node -e "new Function(require('fs').readFileSync('s.js','utf8'))"`.
   - Open the page in headless Chrome (Playwright), go through the screens you changed,
     and confirm there are no console errors.
5. **Push the branch: this publishes an update to the test app.**
   - Any branch other than `main` builds the **separate test app** («مصاريفي تجريبي»,
     package `com.masarif.app.test`). It installs next to the real app, starts empty,
     has sync turned off, and shows an orange "test version" bar.
   - The build publishes it to the account's **pre-release**, tag `test-<first part of the branch name>`:
     every `eslam/...` branch goes to `test-eslam`, every `partner/...` branch to `test-partner`.
     It is never marked latest, so the real app never sees it. The latest push from that account wins.
   - The test app **updates itself from its settings** (Settings → update), exactly like the real
     app, from its account's pre-release. Its version is `<base version>.<run number>`.
   - First install: send the person the direct link
     `https://github.com/eslamelfayoumy94-design/masarif/releases/download/test-eslam/masarif.apk`
     (Eslam) or `.../download/test-partner/masarif.apk` (the partner)
     (`masarif-lite.apk` if the full build is blocked). After that, updates come through settings.
   - To test with real numbers, the person opens a backup from the real app inside the test app.
   - Never ask anyone to install a branch build over the real app.
6. **Wait for the person to test.** Fix and push again as needed; each push is a new test update.
7. **Merge only when the person tells you to** (for example «ادمج», «نفذ الدمج», «نزّل الإصدار»),
   after they have confirmed the final change on the test app. Then follow "Releasing" below.
   The release reaches the real app, and users update it from the real app's settings.

## Releasing (only after the person says to merge)

1. Merge `origin/main` into the branch again (someone may have released meanwhile).
2. Read the current `versionCode` and `versionName` in `app/build.gradle`. Bump the
   second number of the name and add 1 to the code, for example after `10.29` / `163`:
   `python3 tools/bump.py 10.30 164`
3. Write `RELEASE_NOTES.md` in Arabic (short, numbered list of what changed).
4. Add the same entry at the top of `CHANGELOG.md`, with the date.
5. Commit and push the branch, then bring it into `main`:
   - The partner: open a PR into `main` with an Arabic description and **squash-merge** it.
   - Eslam's sessions (admin): fast-forward `main` to the branch and push.
6. The push to `main` runs "Build APK", which publishes release `v<run number>` as latest
   (Android full + lite, Windows), and "Publish iPhone web app" (only when `web/**` changed).
7. **Verify** when the run finishes: download `masarif.apk` from the latest release and run
   `unzip -p masarif.apk assets/index.html | cmp - web/index.html`, and check its package is
   `com.masarif.app` (not `.test`).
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

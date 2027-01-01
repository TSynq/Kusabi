# Kusabi

Android app that patches the LINE app on the user's own device: get LINE, patch it, sign it, let the user uninstall the original, install the result. Unofficial, GPLv3, and will be published. README.md (Japanese) is for users and contributors, this file is for coding agents.

## Architecture

| Module | Role |
|---|---|
| `app` | The app. Jetpack Compose, MVI, one package per feature. |
| `patches` | The patches, in morphe-patcher format. Also built as an `.mpp` file, so it must not depend on `app` or on Android classes. |

`app` depends on `patches` through its `appJarElements` configuration, because Android builds do not accept `.mpp` files.

Each feature is `app.kusabi.feature.<name>` with three layers:

| Layer | Contains | May depend on |
|---|---|---|
| `presentation` | Compose screens, ViewModel, `UiState`, `Intent` | `domain` |
| `domain` | Models, repository interfaces, use cases. Plain Kotlin: no Android, no morphe-patcher | nothing |
| `data` | Repository implementations: Android APIs, files, morphe-patcher | `domain` |

- The screen sends an `Intent` to the ViewModel. The ViewModel exposes exactly one `UiState` as a `StateFlow`. What the user can do next is derived from the state in `UiState`, not decided in the screen.
- `presentation` never uses `data`. They are connected by hand in `MainActivity`, the only place that knows both.
- A feature does not use another feature's `presentation` or `data`.
- Add a use case only when logic is too complex for a ViewModel or shared between screens.

`feature/patcher` today:
- `TargetAppRepository` / `InstalledTargetAppRepository`: which LINE is installed, and whether it is original and supported.
- `PatchedAppRepository` / `LocalPatchedAppRepository`: creates, keeps and installs the patched copy. The copy is in `filesDir/patched`, complete as soon as that folder exists (written to `patched.tmp`, then renamed).
- `OriginalAppRepository` / `LocalOriginalAppRepository`: keeps the original LINE files for future patching in `filesDir/original` (written to `original.tmp`, then renamed).
- `SigningKeyRepository` / `LocalSigningKeyRepository`: saves the key to a file the user picks, and restores it only when Kusabi has no key.
- `COMPATIBILITY_LINE` in `patches` is the only source for LINE's package name, signatures and supported versions.

## Must stay true

- Uninstalling LINE destroys the user's chats. Never offer it before a complete, installable patched copy exists, and never delete that copy before it is installed, unless the user confirms discarding it or cancels while the original is still installed.
- All split APKs of one app need the same signature.
- `signing.keystore` is never overwritten or deleted: without it, patched LINE cannot be updated.
- Android's backup holds only `signing.keystore`, and only when it is end-to-end encrypted (`data_extraction_rules.xml`): its password is public.
- No LINE APKs, decompiled LINE code, keys or personal data in git. No `INTERNET` permission.

## Rules

- Make the smallest complete change. Do not reformat, rename, move or refactor code the task does not need. No new dependency, Gradle or version change unless the task asks for it.
- Reuse what exists and write like the code around it. No abstraction for a future need.
- Comments and identifiers are in plain English. Comment only a reason the code cannot show. A deliberate limit is marked `shortcut: <limit>, <when to upgrade>`.
- UI texts are in Japanese, in `values` (the default, because most LINE users are Japanese), in words a non-expert understands. Other languages are added later as translations.
- New logic gets a small JVM unit test.
- Do not read or change `work/` (extracted third-party files) or `graft/` (a tool's cache).
- Do not commit, stage, or use adb unless the task says so.

## Commands

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew build :patches:buildAndroid
```

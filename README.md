# KirinManager

KirinManager is a single Android application combining an app manager, patch manager, and an on-device patching workflow.

## Current implementation

- Material 3 Android Manager with Apps, Patches, Sources, and Settings sections.
- Import a single APK through Android's Storage Access Framework.
- Copy imported APK files into private app storage with a 1 GiB size limit.
- Inspect package name, app label, version, split metadata, and signer certificate SHA-256.
- List and remove imported APK copies.
- Shared patch metadata API and catalog metadata validator.
- GitHub Actions CI for unit tests and debug APK builds.

**Important:** APK import and package inspection are implemented, but this is not yet a functioning APK patcher. The app does not currently modify DEX/resources, rebuild packages, sign patched output, or install split packages. Device-level testing of the import workflow is still pending.

## Repository layout

| Folder | Responsibility |
| --- | --- |
| app | Android Manager UI and APK import |
| core/patch-api | Shared patch contracts |
| core/patch-engine | Catalog validation and future patch orchestration |
| features | Manager feature boundaries |
| patches | Patch catalog metadata |
| patch-modules | Independent patch implementations |
| integrations | APK source/import, GitHub sources, optional Shizuku |
| tools | Development and validation tools |
| docs | Architecture and build documentation |
| release notes | Release notes and template |

## Build

Requirements: JDK 17, Android SDK Platform 35, Gradle 8.9.

- `gradle assembleDebug`
- `gradle test`
- `gradle :app:lintDebug`

There is no committed Gradle Wrapper yet. CI provisions Gradle 8.9 directly.

## CI and test APK

Pushes to main and manual workflow dispatch run unit tests and build the debug APK. After a successful main push or manual dispatch, the workflow publishes or overwrites the APK in the GitHub Release named **KirinManager Test Build** (tag: testing). Pull requests run checks without publishing a release. APKs are not uploaded as Actions artifacts.

CI run #4 verified the Android SDK/Gradle setup and initial build. CI run #5 passed unit tests and assembled the APK with the APK import feature.

## APK source policy

APKMirror is treated as an external source. The current workflow is user-driven: download through its normal interface, then import the APK through Android's document picker. This project does not scrape APKMirror or redistribute third-party APKs.

## Licensing

Before integrating an upstream patch engine, inspect its exact license and preserve required notices and source-distribution obligations. Do not copy upstream branding or assume a similar workflow permits copying implementation code.

See [roadmap.txt](roadmap.txt) for the staged implementation plan.

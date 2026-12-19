# KirinManager

KirinManager is a single Android application combining an app manager, patch manager, and an on-device patching workflow.

## Initial target apps

The first patch targets are fixed in this order:

| Priority | App | Android package | Initial profile |
| --- | --- | --- | --- |
| 1 | YouTube | `com.google.android.youtube` | Official Play build |
| 2 | YouTube Music | `com.google.android.apps.youtube.music` | Official Play build |
| 3 | Telegram | `org.telegram.messenger` | Google Play build |
| 4 | Instagram | `com.instagram.android` | Official Play build |

Telegram's direct-download build uses `org.telegram.messenger.web`; it is handled as a separate compatibility profile, not treated as interchangeable with the Play build. Patch modules must declare exact target package IDs and supported app-version ranges. An app being listed here does not mean its patches are implemented yet.

## Current implementation

- Material 3 Manager with Apps, Patches, Sources, and Settings sections.
- Import a single APK through Android's Storage Access Framework.
- Copy imported APKs into private app storage with a 1 GiB size limit.
- Inspect package name, app label, version, split metadata, and signer certificate SHA-256.
- Add HTTPS GitHub Raw JSON catalog sources, enable/disable them, refresh, cache, and remove them.
- Parse catalog schema v1 with bounded size/count, strict validation, optional APK/device compatibility metadata, and typed patch options.
- Patch Manager Simple Mode and Expert Mode with target-package filtering.
- Exact package-profile recognition for the four initial targets, with Telegram Play/direct builds kept separate.
- Evaluate exact package, version code/name, signer SHA-256, Android SDK, ABI, APK input type, and device form factor before a patch can be selected; unknown required facts are treated as indeterminate.
- Validate typed toggle, text, choice, slider, and color option definitions and user values.
- Inspect provisional signed patch-bundle archives through a bounded ZIP stream, validate the manifest signature against a source-pinned signer fingerprint, and hash every declared payload without extracting or executing it.
- Persist source signer fingerprints with atomic first-use pinning, compare-and-set key rotation, explicit confirmation gates, and source-removal cleanup.
- Import local signed bundles into quarantine, review/trust the signer, store verified bundle metadata privately, and expose its patch definitions to Patch Manager.
- Preview dependency-first patch plans and detect unknown dependencies, cycles, duplicate IDs, unsupported app versions, compatibility failures, and conflicts.
- Create isolated per-job temporary workspaces with path-traversal rejection, symbolic-link protection, and scoped cleanup.
- Compile separate YouTube, YouTube Music, Telegram, and Instagram Gradle modules into the same Manager APK; all common patch contracts and logic remain shared in `core/`.
- Register all target modules in the Manager and validate that each patch package ID belongs to its owning module.
- Show the selected app's registered target module and current patch-definition count in Patch Manager.
- Expert Mode exposes typed patch option controls; option values are validated before a plan is accepted.
- Study the Morphe Manager source/bundle workflow as an Android design reference; see [docs/morphe-manager-reference.md](docs/morphe-manager-reference.md).
- GitHub Actions CI builds and tests the app, then updates the test APK in GitHub Releases.

**Important:** KirinManager still does not modify DEX/resources, rebuild APKs, sign patched output, or install split packages. The Manager now validates compatibility and option metadata and previews plans only. The target Gradle modules are registered but their patch lists are empty; no app-specific patch payload is implemented yet. The signed-bundle inspector, persistent signer-pin repository, local bundle import/review screen, and verified metadata library are implemented. Bundle payload execution, APK transformation/rebuild/signing, and device validation are not implemented. The next stage is completing bundle trust/source management and selecting a license-compatible patch backend, then building the isolated Android patch process. No Morphe code or executable patch bundle is copied. Device-level validation remains pending.

## Repository layout

| Folder | Responsibility |
| --- | --- |
| app | Android Manager UI, APK import, and catalog source storage |
| core/patch-api | Shared patch, catalog, and source contracts |
| core/patch-engine | Catalog and typed metadata parsing, compatibility evaluation, plan resolution, and safe temporary workspaces |
| features | Future Manager feature modules |
| patches | Catalog schema and metadata |
| patch-modules/youtube | YouTube Gradle module and YouTube-specific patch definitions/tests |
| patch-modules/youtube-music | YouTube Music Gradle module and target-specific patch definitions/tests |
| patch-modules/telegram | Telegram Gradle module, with separate Play/direct-download source folders |
| patch-modules/instagram | Instagram Gradle module and Instagram-specific patch definitions/tests |
| integrations | APK source/import and optional Shizuku |
| tools | Development and validation tools |
| docs | Architecture and build documentation |
| release notes | Release notes and template |

Shared logic stays in `core/`; target folders must not contain duplicated common implementations. The target Gradle modules and Manager registry are implemented, but their patch lists are currently empty until the executable bundle format and backend are finalized.

## Build

Requirements: JDK 17, Android SDK Platform 35, Gradle 8.9.

- `gradle test`
- `gradle assembleDebug`
- `gradle :app:lintDebug`

There is no committed Gradle Wrapper yet. CI provisions Gradle 8.9 directly.

## CI and test APK

Pushes to main and manual workflow dispatch run unit tests, Android Lint, and build the debug APK. After a successful main push or manual dispatch, the workflow publishes or overwrites the APK in the GitHub Release named **KirinManager Test Build** (tag: testing). Pull requests run checks without publishing a release. APKs are not uploaded as Actions artifacts.

## APK sources

APKMirror is treated as an external source. Download through its normal interface, then import the APK through Android's document picker. This project does not scrape APKMirror or redistribute third-party APKs.

## Catalog source safety

Catalog sources currently accept HTTPS files hosted on raw.githubusercontent.com only. Catalog downloads are capped at 1 MiB and use network timeouts. Catalogs are metadata only: they cannot execute scripts or arbitrary commands. Never add private signing keys to a catalog or this repository.

## Licensing

Before integrating an upstream patch engine, inspect its exact license and preserve required notices and source-distribution obligations. Do not copy upstream branding or assume a similar workflow permits copying implementation code.

See [roadmap.txt](roadmap.txt) for the staged implementation plan.
Patch engine research: see [Android patch engine assessment](docs/patch-engine-assessment.md) before choosing a runtime dependency.

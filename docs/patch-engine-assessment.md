# Android patch engine assessment

**Status:** Research completed; integration is not started.

## Scope

KirinManager is currently an Android phone/tablet project. Windows and desktop work remain deferred. The first target order is YouTube, YouTube Music, Telegram, then Instagram.

## Candidate reviewed: ReVanced Patcher v22.0.1

The official ReVanced Patcher project describes itself as a library used by ReVanced Manager and ReVanced CLI. Its API supports Dalvik bytecode patching, APK resource patching, and direct APK file modifications. Its v22.0.1 source contains a Kotlin Multiplatform Android Library target with minSdk 26 and compileSdk 36.

Relevant upstream references:

- Project and API overview: https://github.com/ReVanced/revanced-patcher
- Reviewed stable source tag: https://github.com/ReVanced/revanced-patcher/tree/v22.0.1
- Android/patcher module build configuration: https://github.com/ReVanced/revanced-patcher/blob/v22.0.1/patcher/build.gradle.kts
- Patch API usage and .rvp bundle loading: https://github.com/ReVanced/revanced-patcher/blob/v22.0.1/docs/2_patcher_intro.md
- ReVanced Manager v2 architecture notes: https://dev.revanced.app/announcements?id=20-release-of-revanced-manager-v2

### Integration constraints

1. **License:** ReVanced Patcher is GPL-3.0. KirinManager currently has no root LICENSE file. Do not add the library or distribute a combined build until the repository license and required notices/source obligations are decided.
2. **Build toolchain:** the reviewed patcher tag uses AGP 9.0.0, Kotlin 2.3.10, Gradle 9.3.1, and compileSdk 36. KirinManager currently uses AGP 8.7.3, Kotlin 2.0.21, Gradle 8.9, and compileSdk 35. Treat the patcher as a migration project, not a drop-in dependency.
3. **Package access:** upstream setup documentation says GitHub Packages authentication may be required and documents a `read:packages` token when dependency resolution fails. No package credential is configured in KirinManager CI. Never commit a personal token or place it in source files.
4. **Patch format:** upstream documentation loads executable patches from an `.rvp` bundle. KirinManager's current JSON catalog is metadata-only and cannot execute those patches. A dedicated bundle adapter, integrity verification, trust policy, and exact target/version checks are required.
5. **Packaging remains separate:** patching DEX/resources does not itself finish APK alignment, output verification, user-controlled signing, or Android installation. These stages need their own tested pipeline.
6. **Stable versus development builds:** prefer a reviewed stable release for the first proof of concept. Do not consume a development/pre-release artifact automatically.

## Current compatibility baseline

| Setting | KirinManager | Reviewed Patcher v22.0.1 |
| --- | --- | --- |
| minSdk | 26 | 26 |
| compileSdk | 35 | 36 |
| Android Gradle Plugin | 8.7.3 | 9.0.0 |
| Kotlin | 2.0.21 | 2.3.10 |
| Gradle | 8.9 | 9.3.1 |
| License | Not declared | GPL-3.0 |

The matching minSdk is useful, but it does not make the builds or license automatically compatible.

## Recommended next sequence

1. Decide the root repository license before adding a GPL-3.0 engine.
2. Prove dependency resolution and update the Android toolchain on a separate change with CI coverage.
3. Build a harmless end-to-end sample patch for a disposable test APK on a real Android device.
4. Implement a signed/trusted patch-bundle source format separately from the current metadata catalog.
5. Add progress, cancellation, temporary-workspace cleanup, output verification, signing, and install hand-off.
6. Only then start target-specific patch modules, beginning with YouTube and then YouTube Music.

Until these gates pass, KirinManager remains an APK manager with a metadata patch planner, not an APK patcher.

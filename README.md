# KirinManager

KirinManager is a single Android application combining an app manager, patch manager, and on-device patching workflow.

## Current status

This first commit adds the Android/Compose project scaffold, a Material 3 starter screen, shared patch metadata contracts, a catalog validator with unit tests, architecture documentation, and GitHub Actions CI.

**This is not yet a functioning APK patcher.** APK import, split-package processing, DEX/resource modification, rebuild, signing, and installation remain roadmap work. The current patch engine validates metadata only and does not modify APK files.

## Repository layout

| Folder | Responsibility |
| --- | --- |
| app | Android Manager UI |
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

- gradle assembleDebug
- gradle test
- gradle :app:lintDebug

There is no committed Gradle Wrapper yet. CI provisions Gradle 8.9 directly.

## CI and test APK

Pushes and pull requests to main run tests and build the debug APK. A manual workflow dispatch publishes or overwrites the test APK in the GitHub Release named **KirinManager Test Build** (tag: testing). APKs are not uploaded as Actions artifacts.

## APK source policy

APKMirror is treated as an external source. The planned first workflow is user-driven: download through its normal interface, then import the file through Android's document picker. This project does not scrape APKMirror or redistribute third-party APKs.

## Licensing

Before integrating an upstream patch engine, inspect its exact license and preserve required notices and source-distribution obligations. Do not copy upstream branding or assume a similar workflow permits copying implementation code.

See roadmap.txt for the staged implementation plan.

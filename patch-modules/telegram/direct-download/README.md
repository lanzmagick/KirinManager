# Telegram — direct-download build

- **Target:** Telegram
- **Profile:** `telegram-direct`
- **Package:** `org.telegram.messenger.web`
- **Distribution:** Official direct-download build
- **Priority:** Secondary compatibility profile

## Scope

Keep only direct-download Telegram-specific patch definitions, compatibility declarations, resources, and tests here.

This is not an alias for the Google Play profile. Never inherit Play-build compatibility or signer assumptions. Every patch must explicitly target this package and use independently verified version constraints.

Reusable patch APIs and algorithms belong in shared `core` modules.

## Status

[WIP] The Telegram Gradle module compiles this target directory separately. No executable direct-download patches or APK transformation workflow is implemented.

Enable this profile only after its package, version, signer, and patch compatibility are independently tested.

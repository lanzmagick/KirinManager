# Telegram — Google Play

- **Target:** Telegram
- **Profile:** `telegram-play`
- **Package:** `org.telegram.messenger`
- **Distribution:** Google Play build
- **Priority:** 3

## Scope

Keep only Telegram Google Play-specific patch definitions, compatibility declarations, resources, and tests here.

Do not assume direct-download build compatibility. Reusable patch APIs and algorithms belong in shared `core` modules.

## Status

[WIP] The Telegram Gradle module compiles this target directory separately. No executable Telegram Play patches or APK transformation workflow is implemented.

Before enabling patches, verify package identity, version name/code, signer fingerprint, dependencies, conflicts, and physical-phone results.

# YouTube Music patch module

- **Target:** YouTube Music
- **Profile:** `youtube-music-play`
- **Package:** `com.google.android.apps.youtube.music`
- **Distribution:** Official Google Play build
- **Priority:** 2

## Scope

Keep YouTube Music-specific patch definitions, version compatibility declarations, resources, and tests in this folder.

Reusable patch APIs, catalog parsing, compatibility algorithms, and workspace logic must remain in the shared `core` modules. Do not copy shared implementations into this folder.

## Status

[WIP] Gradle module and Manager registration are implemented. No executable YouTube Music patch definitions, APK transformation, rebuild, or signing workflow is implemented yet.

## Before implementation

- Verify the original APK package, version name/code, and signer.
- Record exact supported app versions and any required signer fingerprints.
- Declare patch dependencies, conflicts, typed options, and minimum patch API version.
- Add unit tests and a harmless end-to-end test before enabling a patch in the Manager.
- Validate the complete patch flow on a physical Android phone.

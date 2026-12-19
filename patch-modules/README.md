# Target-specific patch modules

KirinManager keeps one Android Manager and one shared patching architecture. Each target directory is an actual Gradle module contributing its app-specific definitions to the same Manager application.

## Layout

```text
patch-modules/
├── youtube/
│   └── src/main/YouTubePatchModule.kt
├── youtube-music/
│   └── src/main/YouTubeMusicPatchModule.kt
├── telegram/
│   ├── src/main/TelegramPatchModule.kt
│   ├── google-play/TelegramGooglePlayTarget.kt
│   └── direct-download/TelegramDirectDownloadTarget.kt
└── instagram/
    └── src/main/InstagramPatchModule.kt
```

All source file paths below this directory are kept to a maximum of four slash separators. Kotlin package declarations remain fully qualified; the source directories are configured explicitly in each module's Gradle file.

## Shared logic

Do not duplicate common logic inside target folders.

- Shared models and contracts belong in `core/patch-api`.
- Shared catalog parsing, compatibility planning, validation, and workspace handling belong in `core/patch-engine`.
- A future runtime/backend belongs in a shared core module after its API and licensing are approved.
- Target modules contain only app-specific patch definitions, compatibility declarations, resources, and tests.

The four target modules are included in `settings.gradle.kts` and connected to the Manager through `TargetPatchModuleRegistry`. Their initial descriptors currently contain no executable patches; the executable bundle format and backend have not been selected yet.

## Target identity and safety

Every patch must declare an exact Android package ID and independently verified compatibility constraints. Never infer compatibility from an app's display name.

Telegram Play and direct-download builds are separate targets:

- Google Play: `org.telegram.messenger`
- Direct-download: `org.telegram.messenger.web`

A patch must not be shared between these variants unless its metadata explicitly declares both package IDs and compatibility has been verified for each.

## Implementation order

1. YouTube
2. YouTube Music
3. Telegram Google Play, then direct-download as a separate compatibility target
4. Instagram

No target-specific patch is implemented merely because its module exists. Do not mark a target complete until its patch code, compatibility declarations, tests, and physical-phone validation pass.

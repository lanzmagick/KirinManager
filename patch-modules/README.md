# Target-specific patch modules

KirinManager keeps one Android Manager and one shared patching architecture. This directory only organizes app-specific patch definitions and resources; it is not a collection of separate applications or repositories.

## Layout

```text
patch-modules/
├── youtube/
├── youtube-music/
├── telegram/
│   ├── google-play/
│   └── direct-download/
└── instagram/
```

## Shared logic

Do not duplicate common logic inside target folders.

- Shared models and contracts belong in `core/patch-api`.
- Shared catalog parsing, compatibility planning, validation, and workspace handling belong in `core/patch-engine`.
- A future runtime/backend belongs in a shared core module after its API and licensing are approved.
- Target folders should contain only app-specific patch definitions, payload/resources, compatibility declarations, tests, and notes.

The target folders are currently documentation scaffolds. They are not Gradle modules and are not included in `settings.gradle.kts`; the executable patch format and backend have not been selected yet.

## Target identity and safety

Every patch must declare an exact Android package ID and independently verified compatibility constraints. Never infer compatibility from an app's display name.

Telegram Play and direct-download builds are separate targets:

- Google Play: `org.telegram.messenger`
- Direct-download: `org.telegram.messenger.web`

A patch must not be shared between these variants unless its metadata explicitly declares both package IDs and the compatibility has been verified for each.

## Implementation order

1. YouTube
2. YouTube Music
3. Telegram Google Play, then direct-download as a separate compatibility target
4. Instagram

No target-specific patch is implemented merely because its folder exists. Do not mark a target complete until its patch code, compatibility declarations, tests, and physical-phone validation pass.

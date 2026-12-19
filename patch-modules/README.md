# Target-specific patch modules

KirinManager keeps one Android Manager and one shared patching architecture. Each target directory is an actual Gradle module that contributes its app-specific definitions to the single KirinManager application. The modules share the same API and engine; they are not separate applications or repositories.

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

The four target modules are included in `settings.gradle.kts` and connected to the Manager through `TargetPatchModuleRegistry`. Their initial descriptors currently contain no executable patches; the executable bundle format and backend have not been selected yet.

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

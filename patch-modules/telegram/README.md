# Telegram patch modules

Telegram distributions are kept under one app folder but have separate target subfolders because they use different Android package IDs.

| Variant | Profile | Package |
| --- | --- | --- |
| Google Play | `telegram-play` | `org.telegram.messenger` |
| Direct-download | `telegram-direct` | `org.telegram.messenger.web` |

## Separation rule

Do not share compatibility declarations, APK signer assumptions, or patch selections between variants automatically. Each patch must declare its exact package target. Reuse shared algorithms from `core`; do not duplicate them between the two variant folders.

## Status

[WIP] Gradle module and Manager registration are implemented. The Google Play and direct-download target source directories are separate, but neither variant has executable patches or an APK rebuild/signing flow.

Implement and validate the Google Play profile first. Treat direct-download support as a separate compatibility target.

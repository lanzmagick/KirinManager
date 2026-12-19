# Morphe Manager workflow reference

**Purpose:** Study the Android patch-manager workflow, not copy its implementation.  
**Platform scope for KirinManager:** Android phones/tablets first. Desktop and Windows are deferred.

## Reviewed upstream projects

- [Morphe Manager](https://github.com/MorpheApp/morphe-manager) — Android manager, patch UI, bundle/source management, runtime, storage, signing, and installation.
- [Morphe Patches](https://github.com/MorpheApp/morphe-patches) — the official patch collection.
- [Simple mode guide](https://github.com/MorpheApp/morphe-manager/blob/main/docs/patching-simple-mode.md)
- [Expert mode guide](https://github.com/MorpheApp/morphe-manager/blob/main/docs/patching-expert-mode.md)
- [Patch source guide](https://github.com/MorpheApp/morphe-manager/blob/main/docs/patch-sources.md)
- [Patching process guide](https://github.com/MorpheApp/morphe-manager/blob/main/docs/patching-process.md)
- [Storage and saved data guide](https://github.com/MorpheApp/morphe-manager/blob/main/docs/storage-and-saved-data.md)

The reviewed Manager main snapshot identifies YouTube, YouTube Music, and Reddit as built-in targets. KirinManager will use the Manager workflow as a design reference, not assume Morphe's own patch modules support Telegram or Instagram.

## 1. Source and bundle model

Morphe separates a **patch source** from the app being patched. A source distributes a versioned bundle of executable patches plus metadata; it is not only a JSON list.

Observed behavior:

- Sources can be remote repository/release sources or local bundle files.
- A remote source can publish stable and pre-release channels and report changelog/version information.
- A source can be enabled/disabled, renamed, removed, refreshed, and filtered.
- A source can limit which target apps it contributes.
- A bundle declares its identity, version, and required patcher version.
- The Manager checks the complete archive and its signature before replacing the installed bundle. It pins the accepted signing-key fingerprint and refuses unexpected signer changes until the user explicitly trusts the new key.
- A source update downloads to a staging file, validates it, then atomically replaces the active bundle. A failed update leaves the old good bundle intact.
- Bundle loading has safeguards for malformed bundles that repeatedly crash the process.

**KirinManager decision:** keep the current small JSON catalog only as a discovery/index format during transition. The executable format should be a separate versioned Kirin Patch Bundle (proposed extension: `.kpb`; not frozen yet). It will contain a manifest, patch metadata, and compiled patch payload. A bundle must pass archive limits, manifest validation, signature verification, patcher-API compatibility, and target checks before activation.

## 2. Patch compatibility and metadata

Morphe does not match patches by display name alone. Patch metadata can describe:

- Exact Android package IDs and whether the patch is app-specific or universal.
- Supported app version names and build/version codes.
- Expected original APK signing-certificate fingerprints.
- Minimum Android SDK requirements.
- APK input type, ABI/version-code details, device form factor, and experimental versions.
- Patch category, description, default selection, and typed user options.
- Availability states such as required, enabled, disabled, or unavailable for a particular install/runtime configuration.

**KirinManager decision:** the current target registry remains the first identity gate, then each bundle patch must independently declare the exact target package and supported app-version range. Compatibility checks must include the original signer where the bundle declares it. Version-name matches alone are not sufficient when version codes or signing identities are constrained.

The four primary targets remain:

1. YouTube — `com.google.android.youtube`
2. YouTube Music — `com.google.android.apps.youtube.music`
3. Telegram Google Play — `org.telegram.messenger`
4. Instagram — `com.instagram.android`

Telegram direct-download `org.telegram.messenger.web` remains a separate, non-primary profile. It must have its own target compatibility declarations and must never inherit Play-build compatibility automatically.

## 3. Simple mode and Expert mode

### Simple mode

Morphe's Simple mode chooses a curated source/default selection, recommends the exact app version its patches support, and guides the user to provide the untouched original APK. The user does not have to configure each patch.

KirinManager's intended behavior:

1. Choose one supported target app.
2. Show the source and exact recommended app version.
3. Mark installed, saved, and downloaded APK versions clearly.
4. Let the user import an original APK or follow a download guide.
5. Verify package ID, app version/build code, and original signing certificate.
6. Apply the curated patch selection and defaults.
7. Show progress, then offer install, save, and share.

### Expert mode

Morphe's Expert mode exposes available patches, categories, search, selection state, per-patch typed options, and version/source controls. It can restore recommended or previously saved selections. Multiple sources are kept visibly separate, and combining independent sources warns about compatibility risks.

KirinManager's intended behavior:

- List only patches that name the selected package, with universal patches shown separately.
- Separate compatible, incompatible, experimental, and unavailable patches; explain why a patch cannot be selected.
- Search by patch name/description and group by category.
- Configure validated typed options and show modified/default states.
- Restore recommended selection or saved per-app selection.
- Keep selections/options keyed by app, source, and patch identity.
- Make cross-source patch mixing explicit and warn before applying a mixed selection.

A patch option is not just an unvalidated string. It needs a type, default, validation rules, and UI hint (for example toggle, text, choice list, color, slider, file, or image).

## 4. On-device patch pipeline

Morphe presents patching as three user-visible stages:

1. **Preparing:** load patch bundles, validate/select patches, prepare the original APK, and merge split APKs when necessary.
2. **Patching:** apply selected patches one by one, reporting the active patch and completed count.
3. **Saving:** rebuild/write the APK and sign it with the persistent user key.

The input can come from a user-selected file or an installed app. Split archives are prepared into an input the patcher can use; OBB files are kept separate when a merged APK would otherwise lose them. Optional device-architecture optimization removes unneeded ABI, locale, and density splits/native libraries.

**KirinManager decision:** start with a verified single-APK flow, then add split-set processing as a separate tested phase. Never patch the original in place. Keep original, staged, intermediate, and final output paths separate. A failed run must not replace the last known-good output.

## 5. Runtime isolation, progress, and cancellation

Morphe does not run the whole patch session on the UI process. Its patcher core is hosted in a dedicated process/service. A serializable request describes the input/output paths, source bundles, selected patch IDs, option values, device configuration, and workspace. The host streams structured events back to the app.

The Manager shows patch counts, preparation/rebuild steps, logs, runtime/memory details, and a foreground notification. Cancellation ends the patch process. It also contains safeguards for bundles that repeatedly kill the process while loading.

**KirinManager decision:** implement an Android `:patcher` process and service boundary before executing third-party patch code. The first implementation should use a bounded Android/ART worker process with structured IPC, foreground notification, cancellable job state, and per-job workspace. An embedded JVM is an optional later optimization only if profiling proves ART insufficient. A separate process is fault containment, not a sandbox: only load bundles from sources the user trusts and whose signatures validate.

## 6. Signing, install, and saved state

Morphe keeps a persistent signing keystore so a repatched app can update the previous patched build without losing app data. It exposes key import/export and certificate fingerprints. It also keeps original APKs, patched APKs, bundles, per-app patch selections, workspaces, and caches in separate storage categories.

After patching, the user can install, save, or share the output. The standard Android installer is the baseline; Shizuku/root installation is optional. Package identity changes (for clone/parallel install) are handled explicitly rather than assumed.

**KirinManager decision:**

- Generate or import a persistent signing key stored in app-private storage; never place it in GitHub, catalogs, or logs.
- Show the certificate SHA-256 and support secure export/import with credentials.
- Save original and patched APKs separately, with storage usage and cleanup controls.
- Verify the rebuilt APK package, version, signer, ZIP integrity, and required metadata before offering installation.
- Start with Android's normal package installer. Shizuku/root modes come later as optional adapters.

## 7. What KirinManager should adopt, and what it should not copy

Adopt the workflow patterns: source/bundle separation, signed source updates, exact version/signature compatibility, Simple/Expert modes, per-app selections, split preparation, separate patch process, structured progress, persistent signing identity, saved APK management, and update/repatch flow.

Do not copy Morphe source files, UI artwork, names, logos, trademarks, bundled patch implementations, or runtime code. Morphe Manager is GPL-3.0 with additional Section 7 conditions and branding restrictions documented upstream. The license of any patcher library/dependency must be checked separately before integration. KirinManager has not yet declared its own root license.

## 8. Implementation order for KirinManager

1. Finalize the bundle/manifest contract and trust model.
2. Extend compatibility metadata and typed patch options.
3. Build the source bundle manager (remote/local, signer pinning, atomic update, changelog).
4. Complete Simple and Expert selection flows, with saved selections per app/source.
5. Implement the isolated patch process and a harmless sample patch.
6. Build, verify, sign, and install a sample output on a physical phone.
7. Add split APK support, storage management, updates, and batch queue.
8. Implement target-specific bundles in the agreed order: YouTube, YouTube Music, Telegram, Instagram.

Until the sample patch passes a phone test end to end, KirinManager remains an APK manager and patch-plan previewer, not a working APK patcher.

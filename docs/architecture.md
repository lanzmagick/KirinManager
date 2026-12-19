# Architecture

## Design

KirinManager is one Android app with separate internal responsibilities for Manager UI, patch metadata, patch orchestration, package processing, integrations, and target-specific patch modules. It does not require one Git repository or one Android application per target.

## Current package-import flow

1. The user selects a package through Android's Storage Access Framework.
2. The app copies the file into its private imported-apks directory with a bounded streaming copy.
3. Android PackageManager inspects package identity, version, app label, split metadata, and signing certificates.
4. The Manager identifies known target profiles by exact package ID and allows the user to remove its private copy. Unknown packages remain importable but are not labelled as initial targets.

The importer currently accepts single APK files only. Split bundle extraction and package-set validation remain future work. The initial target registry covers YouTube, YouTube Music, Telegram, and Instagram; Telegram's direct-download package is deliberately a separate profile.

## Patch catalog and planning

1. A user adds a GitHub raw JSON catalog URL.
2. The source manager accepts only HTTPS URLs on raw.githubusercontent.com and limits downloads to 1 MiB.
3. Catalog schema v1 is parsed and validated. Patch IDs must be unique within a catalog, and dependency/conflict references must resolve.
4. The user chooses an imported APK and loads patch metadata for the exact package.
5. The compatibility evaluator checks package, app version/build code, signer SHA-256, device SDK/ABI, APK input type, and form factor. When a required fact is missing, the result is indeterminate and the patch is disabled.
6. The planner resolves dependencies, detects cycles/conflicts, and returns dependency-first order. Typed option definitions and user overrides are validated before the plan is accepted.

Catalogs contain metadata only. They are untrusted input and cannot execute code. Schema v1 supports optional compatibility constraints and typed toggle/text/choice/slider/color options while retaining backward compatibility with older metadata-only catalogs. A successful plan is a preview, not an APK modification.

## Planned patching data flow

1. Select and integrate a license-compatible DEX/resource patch backend.
2. Execute a reviewed patch plan with progress, cancellation, and safe temporary workspaces.
3. Rebuild and verify the output package.
4. Sign with a user-controlled key and hand off to Android installation.

APK transformation and installation are not implemented.

## Module boundaries

- app: Android entry point, Manager navigation, package import, source manager, and patch selection.
- core/patch-api: shared patch/source/catalog metadata contracts and target profiles.
- core/patch-engine: shared catalog and patch-metadata parsing, validation, source URL validation, compatibility evaluation, plan resolution, and safe workspaces.
- features: future Manager feature modules.
- patches: catalog indexes and metadata.
- patch-modules: four compiled target-specific Gradle modules. Each contributes its own patch definitions, compatibility declarations, resources, and tests while depending on the shared patch API. Shared logic must stay in core.
- integrations: external package/source and optional privilege integrations.

## Target-specific patch folders

All targets live in this repository under `patch-modules/`:

- `youtube/` — `com.google.android.youtube`
- `youtube-music/` — `com.google.android.apps.youtube.music`
- `telegram/google-play/` — `org.telegram.messenger`
- `telegram/direct-download/` — `org.telegram.messenger.web`
- `instagram/` — `com.instagram.android`

These are included Gradle modules compiled into the same Manager APK; they are not separate apps or repositories. Telegram distributions remain separate because their package identities and compatibility must be verified independently.

## Shared logic rule

Implement reusable behavior once in `core/patch-api` or `core/patch-engine`. Each app-specific Gradle module depends on the shared API and contributes only its own definitions, resources, compatibility metadata, and tests. The Manager loads the modules through `TargetPatchModuleRegistry`; `PatchModuleValidator` checks profile references and prevents patch package IDs from crossing module boundaries. Do not copy parsers, resolvers, signer logic, archive validation, or workspace utilities into target modules.

## Compatibility and option validation

`PatchCompatibilityEvaluator` compares an exact package ID against the imported APK and device context. Declared version-code/name, signer, SDK, ABI, APK-type, and form-factor limits are enforced before selection. Missing data for a declared requirement is reported as `INDETERMINATE`, not silently accepted. `PatchPlanResolver` also requires a full device context whenever a patch declares these constraints.

`PatchOptionValidator` validates option IDs, definitions, defaults, and typed overrides. Schema v1 accepts toggle, text, choice, slider, and color controls. Options are validated again immediately before a plan is shown. These values are still metadata; they do not execute code.

## Provisional signed-bundle inspection

The current bundle inspector is a bounded streaming validator, not an execution engine. The provisional archive layout contains:

- `META-INF/kirin/manifest.json` — bundle identity, patch API version, patch metadata, and declared payload paths/sizes/SHA-256 digests.
- `META-INF/kirin/signature.json` — `SHA256withECDSA`, an X.509-encoded EC public key, and a detached signature.
- `payload/**` — inert patch payload bytes referenced by the manifest.

The signature covers the exact raw manifest bytes. Each payload is streamed through SHA-256 and compared with its manifest entry. The inspector uses bounded ZIP streaming, rejects duplicate/unsafe/undeclared paths, applies archive/entry/total-size caps, and never extracts or executes bundle payloads.

The caller must supply the expected pinned public-key fingerprint to obtain a `TRUSTED` result. Without a pin, the result is `TRUST_REQUIRED`; an unexpected signer is rejected. `SharedPreferencesBundleSignerPinStore` persists public signer fingerprints in the app-private source preferences, uses atomic compare-and-set writes, and removes a source pin together with its source. `BundleSignerTrustManager` separates first-use pinning from key rotation; `PatchBundleRepository` requires an explicit confirmation flag for both operations and supports inspecting an unpinned candidate to review a key change. The Bundles screen imports local archives into private quarantine, shows signer fingerprints, and requires explicit confirmation for first-use trust or key rotation. Only after signer pinning and a second archive verification is the bundle moved into private installed storage. Its catalog metadata is then visible in Patch Manager. This does not extract or execute payloads. Remote bundle release updates, atomic remote update/rollback, payload execution, and device validation remain unfinished. The bundle layout and extension remain provisional pending the final backend/API decision. See [bundle format notes](../patches/catalog/BUNDLE_FORMAT.md).

## Security

Treat APK archives, remote catalogs, patch bundles, and patch implementations as untrusted. The importer limits file size, streams to private storage, validates package metadata through Android, and prevents filename traversal when removing imports. The source manager uses HTTPS, a host allowlist, timeouts, and a strict download-size limit.

Never store private signing keys in the repository or CI logs. Before integrating upstream patch-engine code, inspect its exact license, preserve notices, and comply with source-distribution obligations.

## Temporary patch workspaces

The core patch engine provides an isolated workspace manager. Each job gets a unique direct-child directory under the app's configured private workspace root. Workspace-relative path resolution rejects absolute paths, traversal segments, and existing symbolic links. Cleanup walks without following symbolic links and deletes only the selected job directory. This is filesystem containment for trusted in-process patch code, not a security sandbox for hostile code.

## Patch backend decision

The Android patch-backend comparison is recorded in [patch-engine-assessment.md](patch-engine-assessment.md). No third-party patching runtime is currently integrated. The current catalog is metadata-only, and APK transformation, packaging, signing, and installation remain separate unfinished stages.

## Morphe-inspired Android workflow (design reference)

The detailed study is in [morphe-manager-reference.md](morphe-manager-reference.md). KirinManager will adopt the workflow ideas, not upstream source code:

- Separate source bundles from target APKs. A bundle carries a manifest, executable patch payload, and compatibility declarations.
- Verify the bundle archive and signer before activation; pin a source signing key and swap a new bundle atomically only after validation.
- Derive patch availability from exact package, app version/build code, original signer, Android SDK, ABI, APK type, and form factor.
- Offer a curated Simple flow and a configurable Expert flow with typed option validation and saved selections per app/source.
- Run patch jobs in a separate Android process/service with structured requests/events, foreground progress, cancellation, and per-job workspaces.
- Keep original APKs, output APKs, bundles, signing key, and temporary workspaces separate. Verify output before signing/install hand-off.

The current JSON catalog remains metadata-only and must not be mistaken for executable patch code. A proposed Kirin bundle extension (`.kpb`) is not frozen until the manifest, signature, and patcher API contracts are specified.

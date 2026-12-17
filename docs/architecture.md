# Architecture

## Design

KirinManager is one Android app with separate internal responsibilities for Manager UI, patch metadata, patch orchestration, package processing, integrations, and patch modules.

## Current package-import flow

1. The user selects a package through Android's Storage Access Framework.
2. The app copies the file into its private imported-apks directory with a bounded streaming copy.
3. Android PackageManager inspects package identity, version, app label, split metadata, and signing certificates.
4. The Manager lists imported packages and allows the user to remove its private copy.

The import repository does not install, execute, or modify the original APK. It currently accepts single APK files only; split bundle extraction and package-set validation are future work.

## Planned patching data flow

1. Load patch metadata from configured sources.
2. Resolve compatibility, dependencies, and conflicts.
3. Build a deterministic patch plan for review.
4. Execute through a reviewed patch backend.
5. Rebuild and verify the output package.
6. Sign with a user-controlled key and hand off to Android installation.

The patch metadata validator exists, but APK transformation and installation are not implemented.

## Module boundaries

- app: Android entry point, Manager navigation, and package import UI.
- core/patch-api: stable patch metadata contracts.
- core/patch-engine: metadata validation and future planning/execution orchestration.
- features: Manager feature modules.
- patches: catalog indexes and metadata.
- patch-modules: patch-specific implementations.
- integrations: external package/source and optional privilege integrations.

## Security

Treat APK archives, remote catalogs, patch bundles, and patch implementations as untrusted. The importer limits file size, streams to private storage, validates package metadata through Android, and prevents filename traversal when removing imports. A future archive processor must additionally validate paths against traversal, bound decompression, verify package identity/signatures, and isolate temporary workspaces.

Never store private signing keys in the repository or CI logs. Before integrating upstream patch-engine code, inspect its exact license, preserve notices, and comply with source-distribution obligations.

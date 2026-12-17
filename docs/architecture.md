# Architecture

## Design

KirinManager is one Android app with separate internal responsibilities for Manager UI, patch metadata, patch orchestration, package processing, integrations, and patch modules.

## Planned data flow

1. Import a package selected by the user.
2. Inspect package identity, version, signature, and split structure.
3. Load patch metadata from configured sources.
4. Resolve compatibility, dependencies, and conflicts.
5. Build a deterministic patch plan for review.
6. Execute through a reviewed patch backend.
7. Rebuild and verify the output package.
8. Sign with a user-controlled key and hand off to Android installation.

Only the initial UI and patch metadata validation foundation exist today. APK transformation and installation are not implemented.

## Security

Treat APK archives, remote catalogs, patch bundles, and patch implementations as untrusted. Validate archive paths against traversal, bound archive size and decompression, verify package identity and signatures, and isolate temporary workspaces. Never store private signing keys in the repository or CI logs.

Before integrating upstream patch-engine code, inspect its exact license, preserve notices, and comply with source-distribution obligations.

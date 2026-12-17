# Patch catalog

This directory will hold versioned catalog indexes and patch metadata manifests.

Catalog entries should declare target package, supported app versions, dependencies, conflicts, minimum KirinManager version, source revision, and integrity data. Treat remote catalog content as untrusted input and validate it before use.

Do not store third-party APK files or signing keys here.

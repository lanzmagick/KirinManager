# Provisional signed patch-bundle format

**Status:** provisional implementation contract. The final bundle extension and payload runtime are not frozen.

## Archive layout

An archive contains only these files:

```text
META-INF/kirin/manifest.json
META-INF/kirin/signature.json
payload/<declared files>
```

Directory entries, duplicate paths, absolute paths, parent traversal, backslashes, undeclared files, and unknown archive paths are rejected. Payloads are never extracted by the inspector.

## Manifest

The manifest is UTF-8 JSON with these root fields:

| Field | Type | Description |
| --- | --- | --- |
| schemaVersion | integer, currently 1 | Manifest schema |
| bundleId | safe lowercase string | Stable bundle identity |
| name | string | Display name |
| version | string | Bundle version |
| patchApiVersion | integer, currently 1 | Required Kirin patch API |
| patches | array | Patch definitions using catalog schema v1 |
| payloads | array | Payload integrity declarations |

Every payload entry contains `path`, `sizeBytes`, and `sha256`. Paths must begin with `payload/`. Each payload must be non-empty and individually bounded. The sum of payload sizes is also bounded.

Patch definitions are parsed by the same strict catalog parser used by remote metadata. Every patch must target a package registered in KirinManager's exact target registry.

## Detached signature

The signature metadata contains exactly:

- `algorithm`: `SHA256withECDSA`
- `publicKey`: Base64 of the X.509 SubjectPublicKeyInfo EC public key
- `signature`: Base64 of the DER-encoded ECDSA signature

The detached signature covers the exact raw bytes of `manifest.json`. Payload contents are protected by their SHA-256 entries in that signed manifest. The public-key fingerprint is SHA-256 of the encoded public key.

The inspector requires the caller to provide the expected source-pinned fingerprint:

- Matching pinned fingerprint + valid manifest signature + all valid payload digests: `TRUSTED`.
- No fingerprint supplied, but signature and payloads are valid: `TRUST_REQUIRED`; this is not activation permission.
- Fingerprint mismatch, invalid signature, malformed metadata, unsafe paths, or digest mismatch: `REJECTED`.

Source signer pins are stored in app-private preferences and are updated with compare-and-set semantics. First-use trust and key rotation are exposed through repository methods that require an explicit confirmation flag. The user-facing confirmation UI, bundle storage/activation, source release updates, and payload execution remain unfinished.

## Streaming and resource limits

The inspector uses `ZipInputStream` and hashes payload bytes as they are read. It does not buffer payload content or extract files.

| Limit | Value |
| --- | ---: |
| Entire archive file | 256 MiB |
| Manifest | 256 KiB |
| Signature metadata | 16 KiB |
| Single payload | 64 MiB |
| Total payloads | 192 MiB |
| ZIP entries | 512 |
| Payload declarations | 256 |
| Path length | 240 characters |

The stream is consumed through each entry to validate decompressed size and ZIP integrity. Duplicate, directory, traversal, undeclared, and unsupported entries fail closed.

## Important limitation

This implementation only inspects archive structure, manifest metadata, signatures, target-package declarations, and payload digests. It does **not** load, interpret, or execute payloads; it does not patch, rebuild, sign, or install APKs. The runtime/backend and final bundle compatibility contract must be selected before payload activation is added.

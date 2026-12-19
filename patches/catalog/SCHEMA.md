# Patch catalog schema v1

A catalog is a UTF-8 JSON document served from a trusted HTTPS source. Compatibility and typed options are optional additions to schema v1; older metadata-only catalogs remain valid.

| Root field | Type | Required |
| --- | --- | --- |
| schemaVersion | integer, currently 1 | Yes |
| name | string, up to 100 characters | No |
| patches | array, maximum 500 entries | Yes |

| Patch field | Type | Required |
| --- | --- | --- |
| id | unique string, up to 128 characters | Yes |
| targetPackage | Android package name | Yes |
| name | string, up to 120 characters | Yes |
| description | string, up to 2,000 characters | Yes |
| version | string, up to 64 characters | Yes |
| category | string, up to 80 characters | No |
| author | string, up to 120 characters | No |
| changelog | string, up to 2,000 characters | No |
| supportedAppVersions | array of exact version strings | No |
| dependencies | array of patch IDs from the same catalog | No |
| conflicts | array of patch IDs from the same catalog | No |
| enabledByDefault | boolean; defaults to false | No |
| compatibility | object with version, signer, SDK, ABI, APK-type, and form-factor constraints | No |
| options | array of typed option definitions | No |

## Compatibility object

| Field | Type | Description |
| --- | --- | --- |
| minVersionCode | non-negative integer | Inclusive minimum APK version code |
| maxVersionCode | non-negative integer | Inclusive maximum APK version code |
| versionNames | string array | Exact allowed APK version names |
| signerSha256 | array of 64-character hex strings | Allowed original APK signer certificate fingerprints |
| minAndroidSdk | positive integer | Minimum device SDK |
| maxAndroidSdk | positive integer | Maximum device SDK |
| supportedAbis | string array | Allowed device ABIs, for example arm64-v8a |
| supportedApkTypes | enum array | APK_FILE or SPLIT_APK_SET |
| supportedFormFactors | enum array | PHONE, TABLET, or TV |

When a constraint is declared but the APK/device fact is unavailable, the patch is indeterminate and cannot be applied. A missing constraint means that dimension is unrestricted. Package ID is always checked exactly.

## Typed options

Every option requires id, label, type, and defaultValue. description is optional.

- toggle: boolean default.
- text: string default with optional minLength and maxLength.
- choice: choices array of { value, label }; the default must match one entry.
- slider: numeric minValue, maxValue, step, and defaultValue.
- color: #RRGGBB or #AARRGGBB default.

Option IDs must be unique within a patch. Values are type-checked and range-checked before being sent to an execution backend. Script, shell-command, file-path, image-payload, and arbitrary-code option types are not accepted by schema v1.

Catalogs remain declarative metadata only. They cannot contain scripts, executable payloads, arbitrary URLs, shell commands, or signing keys. Patch execution requires a separately reviewed implementation and a compatible backend.

See example-v1.json.

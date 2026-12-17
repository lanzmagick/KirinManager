# Patch catalog schema v1

A catalog is a UTF-8 JSON document served from a trusted HTTPS source.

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

A catalog is declarative metadata only. It cannot contain scripts, executable payloads, arbitrary URLs, shell commands, or signing keys. Patch execution requires a separately reviewed implementation and a compatible backend.

See example-v1.json.

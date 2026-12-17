# Patch modules

Each patch module will be maintained independently and declare metadata through the shared patch API.

Every module must document its target package, supported versions, behavior, dependencies, conflicts, upstream references, applicable licenses, integrity information, and tests.

Downloaded patch code must never be executed solely because it appears in a catalog. Define and review the trust model before implementing module loading.

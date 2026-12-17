# APKMirror import integration

APKMirror is an external source for original packages. The planned initial workflow is user-driven:

1. The user obtains the package through APKMirror's normal interface.
2. The user selects the downloaded APK or supported bundle through Android's Storage Access Framework.
3. KirinManager inspects package identity, version, signing certificate, and split relationships.
4. The package is accepted only when the selected patch set declares a compatible target.

Do not scrape APKMirror pages, bypass access controls, or redistribute third-party APKs. Any future direct integration must use a permitted and stable interface.

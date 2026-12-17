# Building KirinManager

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.9.

From the repository root:

- gradle assembleDebug
- gradle test
- gradle :app:lintDebug

There is no committed Gradle Wrapper in this initial scaffold. CI provisions Gradle 8.9 directly. Add a wrapper after generating and verifying its scripts and JAR from an official Gradle distribution.

The debug build is a Manager UI and architecture scaffold, not a usable APK patcher. Package import, split handling, patch execution, APK signing, and installation are future work.

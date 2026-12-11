# physical-device-dev-deployment Specification

## Purpose

Позволяет разработчику проверять новые версии игры на физическом устройстве с установленной сборкой закрытого тестирования Google Play.

## Requirements

### Requirement: Independent development installation
The dev APK SHALL use the release application ID plus `.dev` (currently `com.cosmicpickle.citychain.dev`) and run as a separate application with its own private storage.

#### Scenario: Distinguishable launcher labels
- **WHEN** Android displays the dev app in the launcher
- **THEN** its label SHALL be `City Chain.dev` for English and the default resource, `Города.dev` for Russian, and `Міста.dev` for Ukrainian.

#### Scenario: Play closed test is already installed
- **WHEN** the developer installs the dev APK alongside the Play package
- **THEN** both packages can be launched independently and settings, scores, statistics and saved sessions belong to their respective installations.

#### Scenario: Compatible dev update
- **WHEN** the command runs again with a compatible APK signed by the same dev key
- **THEN** Android updates the dev package in place and retains its private data and the existing Play installation.

### Requirement: Single-script implementation
The entire implementation SHALL reside in `scripts/build-and-deploy-dev.ps1`.

#### Scenario: Temporary build configuration
- **WHEN** the developer runs the script
- **THEN** it generates its Gradle configuration and resource overrides temporarily and cleans them up on success or failure without editing project sources.

### Requirement: Build and deploy from PowerShell

The command `.\scripts\build-and-deploy-dev.ps1` SHALL build the current dev APK from the project root using the Android Studio JBR, check the exact application ID inside that APK, and install it on the single authorized physical USB target. Script messages SHALL be in English.

#### Scenario: One device is available
- **WHEN** the build succeeds, the packaged ID is the expected dev ID and one authorized USB device is available
- **THEN** the command installs the verified file on that device and reports its package ID.

#### Scenario: Installation cannot proceed safely
- **WHEN** the build fails, APK identity is unexpected or unreadable, the USB target is unavailable or ambiguous, or Android rejects the update
- **THEN** the command returns a nonzero exit code and leaves existing installations and their data intact.

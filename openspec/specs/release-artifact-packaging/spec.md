# release-artifact-packaging Specification

## Purpose

Define how maintainers produce a signed local Android App Bundle from a named City Chain release configuration.

## Requirements

### Requirement: Build the configured release

The build command SHALL produce a release AAB for com.cosmicpickle.citychain with the configured versionName and versionCode and a verified signature from the project's upload key.

#### Scenario: Internal test release

- **WHEN** a maintainer invokes the script from the project root with build.type set to release and distribution.track set to internal
- **THEN** the script builds the ordinary release application locally with both configured version fields and the expected signer, without a device or Play Console connection.

### Requirement: Deliver a named artifact

The command SHALL place the verified bundle under the configured outputDirectory and releaseName with the filename `app-v<versionName>-<versionCode>.aab`, using the same version values supplied to the build, and report its path in English.

#### Scenario: Release name with spaces

- **WHEN** a successful build specifies artifacts, release name “1.0 - Base functionality”, versionName “1.0” and versionCode 1
- **THEN** the reported file is `artifacts/1.0 - Base functionality/app-v1.0-1.aab` relative to the project root.

#### Scenario: Failed build or retry

- **WHEN** configuration, compilation, signing or verification fails
- **THEN** the command exits with an error in English and retains any previously completed bundle at the destination.

#### Scenario: Successful retry

- **WHEN** the maintainer successfully rebuilds the same named release with identical version values
- **THEN** the destination contains the newly verified bundle.

#### Scenario: Another version in the same release directory

- **WHEN** versionName “1.1-beta” and versionCode 2 are built in the same release directory
- **THEN** the command writes `app-v1.1-beta-2.aab` alongside the previous version.

#### Scenario: Version contains a path separator

- **WHEN** versionName contains a character that Windows forbids in a filename, such as a slash
- **THEN** the command reports a configuration error before building and leaves all existing bundles intact.

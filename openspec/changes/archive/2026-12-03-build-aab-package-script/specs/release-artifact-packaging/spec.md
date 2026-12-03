# Spec Delta

## Purpose

Define how maintainers produce a signed local Android App Bundle from a named City Chain release configuration.

## ADDED Requirements

### Requirement: Build the configured release

The build command SHALL produce a release AAB for com.cosmicpickle.citychain with the configured versionName and versionCode and a verified signature from the project's upload key.

#### Scenario: Internal test release

- **WHEN** a maintainer invokes the script from the project root with build.type set to release and distribution.track set to internal
- **THEN** the script builds the ordinary release application locally with both configured version fields and the expected signer, without a device or Play Console connection.

### Requirement: Deliver a named artifact

The command SHALL place the verified bundle under the configured outputDirectory and releaseName and report its path in English.

#### Scenario: Release name with spaces

- **WHEN** a successful build specifies artifacts and the release name “1.0 - Base functionality”
- **THEN** the final file is `artifacts/1.0 - Base functionality/app-release.aab` relative to the project root.

#### Scenario: Failed build or retry

- **WHEN** configuration, compilation, signing or verification fails
- **THEN** the command exits with an error in English and retains any previously completed bundle at the destination.

#### Scenario: Successful retry

- **WHEN** the maintainer successfully rebuilds the same named release
- **THEN** the destination contains the newly verified bundle.

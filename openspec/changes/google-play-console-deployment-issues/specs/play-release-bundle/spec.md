# Spec Delta

## Purpose

Define the installable identity and upload signature of City Chain releases distributed through Google Play.

## ADDED Requirements

### Requirement: Stable Play identity

The release bundle SHALL declare com.cosmicpickle.citychain as its application ID and provide a working City Chain launcher entry.

#### Scenario: Installation beside a development copy

- **GIVEN** com.example.citygame is installed with local game data
- **WHEN** a tester installs APKs generated from the Play release bundle
- **THEN** City Chain opens under com.cosmicpickle.citychain and the previous installation retains its own data.

### Requirement: Upload-ready release

The release bundle SHALL carry a verifiable signature from the selected upload key and a version code eligible for the intended release.

#### Scenario: Check a release candidate

- **WHEN** the maintainer inspects the signed bundle before uploading
- **THEN** the signer certificate matches the chosen upload certificate and the base manifest contains the intended version code, display version and target SDK.

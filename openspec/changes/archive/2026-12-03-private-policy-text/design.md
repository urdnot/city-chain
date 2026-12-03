# Design

## Context

The merged release manifest has no INTERNET permission. Room stores the playerName and score fields in high_scores.sqlite. DataStore holds preferences and layout measurements. The manifest enables backup and the backup XML files contain no active exclusions. About opens fixed attribution links in an external handler.

## Goals / Non-Goals

Describe these practices in plain English. Preserve the requested repository path and use the conventional English title “Privacy Policy”.

## Decisions

### Draft for review

# Privacy Policy

City Chain is an offline Android game developed by {{DEVELOPER_NAME}}. You can play without creating an account.

Effective date: December 1, 2026
Last updated: December 1, 2026

## Data Collection and Access

The developer does not collect personal information through the game. City Chain reads the city names you enter and, if you choose to save a qualifying score, the player name you provide. A nickname is sufficient. The game does not request access to your contacts, location, camera or microphone.

## Data Usage

The game checks each city against a catalog included in the app, tracks your moves and calculates your score on your device. It uses your language, difficulty and theme preferences to configure the game. It uses screen and keyboard measurements to fit the layout to your display.

## Data Sharing

City Chain does not send your entries, player name, scores or preferences to the developer, advertisers or analytics providers. Anyone who opens the high-score table on your device can see the names and scores listed there.

## Third-Party Services

City Chain does not use advertising or analytics SDKs. If you select GeoNames or CC BY 4.0 on the About screen, the app opens the link in your browser or another external app. The link contains only the website address. The website’s privacy practices apply when you visit it.

## Data Storage

City Chain saves high scores and the associated player names in a local database. Preferences and layout measurements are stored in the app’s private storage. Depending on your Android device and settings, the system may include this information in a backup or transfer it to another device.

## Data Security

Android restricts other apps’ access to City Chain’s private storage. The developer does not maintain a server with copies of your game records. Android and your backup provider manage any system backups.

## Data Retention and Deletion

A saved name and score stay in the local high-score table until higher scores displace the entry or you remove the game’s data. Preferences stay until you change them or remove the app’s data. To delete all local records, open the Android settings for City Chain and clear its storage, or uninstall the app. A system restore may bring back records from a backup. You can manage backups through your device or backup provider.

## Contact Information

For privacy questions about City Chain, email [public privacy email].

## Publication notes

Keep `{{DEVELOPER_NAME}}` in the Markdown source. Use the confirmed Google Play developer name, **Cosmic Pickle**, in its place in the published copy. Confirm the public email before release. The reference also covers publishing a public read-only HTML page, linking the policy from the app and Play Console, and checking the Data safety declaration. Those are publication steps outside this Markdown change.

# Store submission checklists

The customer owns the store accounts, signing keys, content rights and the final decision to publish. Agents prepare builds and checklists; they never create accounts, hold or print signing keys, or submit on the customer's behalf without explicit confirmation. Store rules change: confirm current requirements in each store's documentation before submitting.

## Common (all stores)
- [ ] Brand finished via `app.config.json` (name, icon, splash, colors); no placeholder SDK branding or trademarks without permission (`TRADEMARKS.md`).
- [ ] Unique app id / bundle id / package name chosen and consistent in the config.
- [ ] Proxy deployed over HTTPS; app points at it; no app token anywhere in the app.
- [ ] Reviewer access: a working viewer username and password for the store reviewer, supplied in the store's review notes field (not in the repo).
- [ ] Privacy policy URL and support URL; data-collection answers match actual behavior (viewer credentials go only to the proxy).
- [ ] Content rights confirmed for everything the account streams; age rating questionnaire completed.
- [ ] `make validate test build` passed; device checklist done on a real device and reported passed/failed/blocked.

## Roku Channel Store
- [ ] Roku developer account; channel created in the developer dashboard.
- [ ] Package signed with the channel's signing key (kept by the customer); re-use the same key for updates.
- [ ] Channel art (poster, splash, icon) at Roku's required sizes; content-metadata and rating answers.
- [ ] Roku certification criteria pass on a real device (remote navigation, back behavior, playback errors).

## Google Play (Android) and Amazon Appstore (Fire TV)
- [ ] Google Play: developer account, Play App Signing, release as an `.aab`; target API level meets Play's current requirement; data safety form.
- [ ] Android TV: TV banner and leanback launcher declared; tested with D-pad only.
- [ ] Amazon: developer account, upload the `.apk` for Fire OS; confirm the target is Android-based Fire OS (Vega OS is not covered).
- [ ] Keystore/upload key stored by the customer; never committed.

## Apple App Store (iOS, tvOS)
- [ ] Apple Developer Program membership; App Store Connect record per app.
- [ ] Signing identities and provisioning managed by the customer; archive and upload from Xcode on macOS.
- [ ] Screenshots per required device class; privacy nutrition label; export-compliance (HTTPS-only) answers.
- [ ] tvOS: top-shelf/icon layers at required sizes; Siri Remote focus verified on a device or simulator.
- [ ] Reviewer demo credentials in App Review notes.

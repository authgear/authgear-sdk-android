# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added

- `Authgear.authflow` runs an Authentication Flow with your own UI instead of AuthUI. `Authflow.login`, `signup`, `signupLogin`, `reauth`, `promote` and `accountRecovery` start a flow and return an `AuthflowState` that tells the current step. `AuthflowState.input`, `batchInput` and `refresh` move it on. When the state is an `AuthflowFinishedState`, `finishLogin`, `finishSignup`, `finishSignupLogin`, `finishPromote` or `finishReauth` signs the user in. `AuthflowState.serialize` and `Authflow.restore` resume a flow after the app was ended. `AuthflowLoginLinkState.waitForApproval` waits until the user opens a login link, on this or another device, and `Authflow.inspectLoginLink` and `approveLoginLink` check and approve a link in the app. Each method has a listener form and a `suspend` extension. It needs a server that supports `POST /oauth2/par`, and an OAuth client that is first-party. The enums and `AuthflowData` of a state are open: keep an `else` branch, because a later release may add entries.
- `com.squareup.okhttp3:okhttp` 4.12.0 is a new dependency, used for the websocket that `AuthflowLoginLinkState.waitForApproval` listens on. The websocket does not use a custom `HTTPClient`: its headers, proxy and certificate pinning do not apply to it.

### Fixed

- The WebView bridge of `WebKitWebViewUIImplementation` no longer drops its reply when the page's URL has a character such as `|` in its path, query or fragment. Before, the page waited for the reply forever.
- An invalid URL in `bridgeAllowedOrigins` is skipped. Before, it turned off the bridge for every origin.
- When a navigation cancels a pending passkey request, the bridge replies with the error `cancelled`, as on iOS. Before, it did not reply.
- `WebKitWebViewUIImplementation` follows the device's dark mode. Its activity used a light-only theme, so the page stayed light in dark mode. When `actionBarButtonTintColor` isn't set, the back and close icons are now dark in light mode and light in dark mode; before, they were always white. The status bar and navigation bar icons follow the same colours.

## [4.2.0](https://github.com/authgear/authgear-sdk-android/compare/4.1.0...4.2.0) (2026-12-03)

### Added

- `WebKitWebViewUIImplementation` lets AuthUI check this device for a passkey when the login page loads, where the device's WebView supports web message listeners. If the device has a passkey for the site, the passkey sheet of Credential Manager appears with no tap; otherwise nothing appears. As in a browser, the request is refused unless its `rpId` is the page's host or a parent domain of it, compared without case. Adds the dependencies `androidx.credentials:credentials` and `androidx.credentials:credentials-play-services-auth` 1.5.0.
- `WebKitWebViewUIImplementation.bridgeAllowedOrigins`: URLs whose origins may use the bridge besides the endpoint's, such as a Custom UI's URL. A URL is ignored unless its scheme is `https`, or it is `http` with the host `localhost`. A listed page can show the passkey sheet in the app, so list only origins you control.

### Changed

- Apps using the SDK must compile with `compileSdk` 35 or higher, because `androidx.credentials:credentials` and `androidx.credentials:credentials-play-services-auth` 1.5.0 require it.
- The activity of `WebKitWebViewUIImplementation` handles rotation and window resizing itself instead of being recreated, so the page is no longer reloaded and a pending passkey sheet stays usable.

### Fixed

- The query of URLs built by the SDK, such as the authorization URL and app2app URLs, encodes a space as `%20` (RFC 3986) instead of `+`. Form bodies of requests to the token endpoint still encode a space as `+`. Keys of both are now encoded too, and neither ends with a trailing `&` any more. (#245)

## [4.1.0](https://github.com/authgear/authgear-sdk-android/compare/4.0.0...4.1.0) (2026-11-11)

### Added

- `AuthenticateOptions.resource` is an optional `resource` (RFC 8707 resource indicator). Access tokens of the resulting session, including refreshed ones, have `aud` set to that resource URI.
- `AuthenticateOptions.scopes` requests the scopes of the API resource given in `resource`. They are merged with the scopes required by the SDK, so the scopes required by the SDK are always requested.
- `Authgear.configure` takes optional `resource` and `scopes`. They are the defaults of every call that takes them, used only when the call does not give its own, which replaces them. The scopes required by the SDK are always merged in. `resource` is never sent for biometric setup, and no default is applied to the app2app request handled by the authenticated app.
- `authenticateAnonymously`, `PromoteOptions`, and `BiometricOptions` take optional `resource` and `scopes`.
- `App2AppAuthenticateOptions` and `App2AppAuthenticateRequest` take an optional `resource`. The authenticating app sends it in the app2app authentication request, and the authenticated app passes it on unchanged.
- `PreAuthenticatedURLOptions.resource` is an optional `resource` of the new session of `makePreAuthenticatedURL`.

## [4.0.0](https://github.com/authgear/authgear-sdk-android/compare/3.0.0...4.0.0) (2026-09-03)

### Breaking

- `AuthgearDelegate.onSessionStateChanged` now takes an additional `error: Throwable?` parameter, so implementations that override it must be updated. It is non-null whenever the session was cleared because a request failed (e.g. `invalid_grant` or `invalid_dpop_proof`), and null for all other reasons. (#235, ref DEV-3680)

### Added

- `UserInfo` now exposes `authenticators` and `recoveryCodeEnabled`, backed by new `Authenticator`, `AuthenticatorKind`, and `AuthenticatorType` types, including a passkey authenticator type and forward-compatible handling of unknown authenticator kinds/types added on the server in the future. (ref DEV-3027)

### Fixed

- The SDK now clears the session on `invalid_dpop_proof` during token refresh, not just `invalid_grant`. Previously a restored refresh token that no longer matched the DPoP key (e.g. after a device-backup restore) left `sessionState` stuck at `authenticated` with refresh retrying forever. (#235, ref DEV-3680)

### Deprecated

- `Page.IDENTITY` is deprecated in favor of `Page.SETTINGS` combined with `changeEmail`/`changePhone`. Existing callers continue to work. (#234)

## [3.0.0](https://github.com/authgear/authgear-sdk-android/compare/2.0.1...3.0.0) (2025-11-05)

See git history prior to this file for changes before 4.0.0.

# AGENTS.md

This repository is the Authgear SDK for Android (Kotlin, published as `com.authgear:android-sdk`). Use the repo docs and skills below as the source of truth for agentic work.

## Repository layout

```
authgear-sdk-android/
├── sdk/                          # The SDK library (namespace com.oursky.authgear)
│   └── src/
│       ├── main/java/com/oursky/authgear/
│       │   ├── Authgear.kt       # Public entry point: listener + Handler methods, suspend extensions
│       │   ├── AuthgearCore.kt   # Internal implementation of every flow (OAuth, refresh, biometric…)
│       │   ├── *Options.kt, On*Listener.kt, *Exception.kt   # Public API types
│       │   ├── *UIImplementation.kt, *Activity.kt           # Custom Tabs / WebView UI, redirect activities
│       │   ├── WebViewBridge.kt  # window.authgearBridge for AuthUI in the WebView (passkeys)
│       │   ├── Persistent*Storage.kt # EncryptedSharedPreferences storage (see NOTE(backup))
│       │   ├── app2app/          # App2App authentication
│       │   ├── dpop/             # DPoP proof provider
│       │   ├── data/             # oauth/, key/ (AndroidKeyStore), assetlink/ repositories
│       │   ├── oauth/            # OIDC request/response models
│       │   └── net/              # HTTPClient interface, DefaultHTTPClient, encoding helpers
│       ├── test/                 # JVM unit tests
│       └── androidTest/          # Instrumented tests (need a device/emulator)
├── sdk-okhttp/                   # Optional OkHttp interceptor (AuthgearInterceptor)
├── javasample/                   # Example app in Java; flavors app1 / app2 (App2App testing)
├── fastlane/Fastfile             # Build / upload the example app AAB to Play internal track
├── scripts/deploy-docs.sh        # Push Dokka output to gh-pages
├── .github/workflows/            # ci.yaml (build, docs, example app), maven.yaml (publish on tag)
├── .github/actions/test/         # Composite "test" action used by both workflows
├── Makefile                      # Build, docs, example-app targets
├── Gemfile, .tool-versions, flake.nix   # Ruby (fastlane) toolchain only
└── CHANGELOG.md, CONTRIBUTING.md, README.md
```

| What you want to change | Where to look |
|---|---|
| A public method on `Authgear` | `sdk/.../Authgear.kt` (listener and `suspend` forms), logic in `AuthgearCore.kt` |
| Authorization request parameters | `*Options.kt`, `oauth/OidcAuthenticationRequest.kt` |
| Token endpoint, refresh, session clearing | `AuthgearCore.kt` (`refreshAccessTokenIfNeeded`, `handleInvalidGrantError`), `data/oauth/` |
| WebView UI / AuthUI bridge / passkeys | `WebKitWebViewUIImplementation.kt`, `WebKitWebViewActivity.kt`, `WebViewBridge.kt` |
| Token and key storage | `Persistent*Storage.kt`, `data/key/KeyRepoKeystore.kt` |
| Biometric login | `Biometric.kt`, `AuthgearCore.kt` (`enableBiometric`, `authenticateBiometric`) |
| App2App | `app2app/`, `AuthgearCore.kt` |
| Example app | `javasample/src/main/java/com/oursky/authgeartest/MainViewModel.java` |

## Documentation map

| Doc | Contents |
|---|---|
| [README.md](README.md) | Overview and links to the getting-started guide and API reference |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Release workflow (changelog, tag, Maven Central) |
| [CHANGELOG.md](CHANGELOG.md) | Keep a Changelog; user-facing changes since 4.0.0 — **written with the `write-changelog` skill** |
| [javasample/README.md](javasample/README.md) | Running the example app against an Authgear server |
| `authgear-server/docs/specs/internal/webview-bridge.md` (sibling repo) | Messages of `window.authgearBridge` |
| https://authgear.github.io/authgear-sdk-android/ | Dokka API reference, built from KDoc by `make docs` |

## Common commands

There is no bootstrap step for the SDK itself: Gradle comes from `./gradlew` (Gradle 8.13, AGP 8.13.2, Kotlin 1.9.23); you need JDK 17 and an Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`). Ruby (`.tool-versions`, `flake.nix`) and `bundle install` are needed only for fastlane.

| Command | What it does |
|---|---|
| `make sdk` | `./gradlew :sdk:assembleRelease` |
| `make sdk-okhttp` | `./gradlew :sdk-okhttp:assembleRelease` |
| `make app` / `make app2` | Build the example app, flavor app1 / app2 (release) |
| `./gradlew :sdk:testDebugUnitTest` | JVM unit tests in `sdk/src/test` (not run by CI) |
| `./gradlew :sdk:connectedDebugAndroidTest` | Instrumented tests; needs a device or emulator |
| `make docs` | Dokka HTML into `build/dokka/htmlMultiModule` |
| `./gradlew :javasample:installApp1Debug` | Install the example app; copy `local.properties.example` to `local.properties` first |

No formatter or linter is configured (no ktlint, detekt or spotless, and CI does not run Android Lint). Follow `kotlin.code.style=official` (`gradle.properties`) and the style of the surrounding file.

### What CI runs

`.github/workflows/ci.yaml`, on every push and PR:

- `test` job: the `.github/actions/test` action, i.e. `make sdk`, `make sdk-okhttp`, `make app`.
- `gh-pages` job: `make docs`; deploys to gh-pages only on `main` of `authgear/authgear-sdk-android`.
- `app` / `app2` jobs: on `main` only, build and upload the example app AABs with fastlane (needs secrets).

`.github/workflows/maven.yaml`, on a tag push: the same `test` action, then `./gradlew publishToMavenCentral`.

## Working rules

- Preserve user changes. Do not revert unrelated edits.
- Keep changes small and targeted.
- Prefer existing local patterns over inventing new ones.
- Keep comments short. Explain *why*, not *what*, and match the comment density of the surrounding file (see the one-line comments in `WebViewBridge.kt`). Longer rationale belongs in the commit message.
- Reuse skills for repeatable workflows.
- If you change code, run the narrowest relevant build or test first (`./gradlew :sdk:compileReleaseKotlin`, `./gradlew :sdk:testDebugUnitTest --tests '...'`), then the CI commands.
- Never silently drop an exception. Pick one of three on purpose:
  - **The call should fail:** throw, or pass it to the listener's failure callback (`Authgear.kt` posts `on…Failed(e)` on the caller's `Handler`).
  - **The call should carry on:** log it with `Log.w(LOGTAG, "...", e)` and continue, as `WebViewBridge.install` does.
  - **An exception is expected:** catch that one type (`catch (e: URISyntaxException)` in `isBridgeAllowedOrigin`) and let everything else through. Do not catch `Throwable`/`Exception` to return `null` unless that is the function's documented contract.
- Never hard-code a string literal that is already defined as a constant or enum: `GrantType.REFRESH_TOKEN`, not `"refresh_token"`; `BridgeMessageType.CREDENTIALS_GET`, not `"credentials.get"`. Reuse an existing list or helper instead of copying it.

### SDK rules

- **The public API is a contract.** Everything not marked `internal` or `private` in `com.oursky.authgear` ships to apps. Make new helpers `internal`. Additive changes are minor releases; removing, renaming or changing a public signature (including an interface method such as `AuthgearDelegate.onSessionStateChanged`) is breaking and needs a major version and a CHANGELOG entry under `### Breaking`. Prefer `@Deprecated` with a replacement (as `Page.IDENTITY`) over removal.
- **Java callers are first-class.** The example app is Java. Public functions with default arguments carry `@JvmOverloads`, and options classes are `data class … @JvmOverloads constructor(…)`. Add new optional parameters at the **end** so existing positional and Java calls keep compiling. Interfaces with default methods rely on `-Xjvm-default=all`.
- **Every async method has two forms** in `Authgear.kt`: a `@MainThread` method taking a listener and `handler: Handler = Handler(Looper.getMainLooper())` that runs on `scope` (`Dispatchers.IO`) and posts the result via `handler.post`, and a `suspend fun Authgear.xxx` extension at the bottom of the file. Add both, with KDoc on the listener form and `@see` on the extension.
- **Experimental API** is marked `@ExperimentalAuthgearApi` (opt-in); it may change without a major bump.
- **Compatibility floors:** Java/JVM target 1.8 with core library desugaring; Kotlin compiler 1.9.23 (dependencies that need Kotlin 2.x cannot be adopted, see the comment on `androidx.credentials` in `sdk/build.gradle.kts`); `compileSdk` 35. The library declares no `minSdk`; newer platform APIs are guarded with `Build.VERSION.SDK_INT` checks or `@RequiresApi`, and biometric and App2App `require` API 23 (`requireMinimumBiometricAPILevel`). A dependency bump that raises the floor for apps (as `androidx.credentials` 1.5.0 raised `compileSdk` to 35) goes in the CHANGELOG under `### Changed` when, as here, such a raise is common practice; dropping an install method is always `### Breaking` (see `write-changelog`).
- **Before touching `security-crypto`, `tink-android` or the storage classes, read every `NOTE(backup)`.** The backup-restore recovery depends on the exact exceptions those versions throw.
- **No secrets in logs or errors.** Never log or put into an exception message an access/refresh/ID token, app session token, code verifier, authorization code, device secret or private key. Existing `Log.w` calls log only fixed messages.
- **WebView bridge origins are a security boundary.** Only the endpoint's origin and `bridgeAllowedOrigins` filtered by `isBridgeAllowedOrigin` may reach `window.authgearBridge`; passkey requests must pass `isRpIdAllowed`. Keep these checks, and their tests in `WebViewBridgeTest.kt`, when changing the bridge.
- **Broadcasts stay inside the app:** result intents use `setPackage(packageName)` and receivers use `RECEIVER_NOT_EXPORTED` on API 33+.
- **Platform parity.** Cross-SDK features (e.g. `resource`/`scopes`, the WebView bridge) are implemented in `authgear-sdk-ios`, `authgear-sdk-js` and `authgear-sdk-flutter` too; the Flutter plugin has its own Kotlin copy under `authgear-sdk-flutter/android/` (e.g. its `WebViewBridge.kt`). When changing shared behaviour, keep names and semantics aligned and mention the sibling follow-up in the PR.
- **Keep the example app compiling.** `make app` is part of CI. When public API changes, update `javasample` (usually `MainViewModel.java`), and add example UI for new options where useful.
- **CHANGELOG:** record every change an app can notice under `## Unreleased`, in the same commit as the change, following the `write-changelog` skill (when an entry is needed, what is breaking, wording, format). Describe the effect for app developers; do not include Linear refs (readers cannot open them). Internal refactors and example-app-only changes do not go there.

## Automated checks

A change is done only when these pass locally (they are what CI's `test` job runs):

```
make sdk
make sdk-okhttp
make app
```

Also run `./gradlew :sdk:testDebugUnitTest` when you touch code covered by `sdk/src/test`, and `make docs` when you change KDoc or public signatures. Instrumented tests (`connectedDebugAndroidTest`) need an emulator; say so if you could not run them.

## Skills

- `update-deps`: audit and update the RubyGems (fastlane) dependencies in `Gemfile.lock`. Gradle dependencies are out of scope.
- `write-changelog`: **use for every change an app can notice**, and when cutting a release (when an entry is needed, what counts as breaking, wording, format, stamping `## Unreleased`).
- `review-pr`: **mandatory before marking any code change complete** (see Verification), also usable on demand for "review this PR/branch".

## Git workflow

### Branching and remotes

- `authgear` is the upstream remote (`authgear/authgear-sdk-android`); `origin` is your personal fork.
- Branch off the latest `authgear/main`; push to `origin`; open the PR from your fork against `authgear/authgear-sdk-android:main`.

### Commit messages

From `git log authgear/main`:

- Imperative, present-tense subject, no trailing period, usually without a prefix: `Refuse a passkey request whose rpId does not match the page`, `Keep WebKitWebViewActivity on rotation`, `Clear session on invalid_dpop_proof during token refresh`.
- Occasional prefixes: `doc:`, `example:`, `ci:`, `feat:`; `[API Breaking]` for breaking changes (`[API Breaking] Support allowedAuthenticatorsOn{Enable,Authenticate}`). Dependabot uses `Bump <gem> from A to B`.
- Body: explain why and any trade-off in plain prose; add `ref DEV-XXXX` when the work has a Linear ticket.
- Keep each commit atomic and self-describing (e.g. #250: bridge, passkey, rotation, CHANGELOG note, each its own commit).

### Pull requests

- PRs are merged with a **merge commit** (individual commits are kept on `main`); the merge subject is the PR title plus `#N`, e.g. `Ask for a passkey when AuthUI loads in WebKitWebViewUIImplementation #250`. Keep the PR title in the same style as a commit subject.

## Releases

Per [CONTRIBUTING.md](CONTRIBUTING.md) and the `write-changelog` skill: a `Release X.Y.Z` PR renames `## Unreleased` in `CHANGELOG.md` to the version and date; after merge, tag the merge commit on `authgear/main` with the bare semver (no `v`) and push the tag to `authgear`. `maven.yaml` then publishes with the tag as the version (`GITHUB_REF_NAME` in `sdk/build.gradle.kts`). The version is not stored in any file.

## Verification

- Public API change: confirm it is additive (or recorded as breaking), Java-callable, has both listener and `suspend` forms, and that `make app` and `make docs` still pass.
- Change an app can notice: confirm a CHANGELOG entry under `## Unreleased`, written per `write-changelog` (under `### Breaking` if an app that works today can stop building or behave differently).
- Kotlin changes: run the narrowest `./gradlew` compile or test task first, then `make sdk`, `make sdk-okhttp`, `make app`.
- **Before marking any code change complete, run the `review-pr` skill on the diff and resolve every Bugs/Security/Performance/Code quality finding it reports** (or say why a finding is a false positive). `review-pr` also runs the CI-equivalent commands; a change is not complete until they pass, not just until the code "looks right".

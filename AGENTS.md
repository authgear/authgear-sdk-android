# AGENTS.md

This repository is the Authgear SDK for Android (Kotlin, published as `com.authgear:android-sdk`). Use the repo docs and skills below as the source of truth for agentic work.

## Repository structure

- `sdk/`: the SDK library, with JVM unit tests in `src/test` and instrumented tests in `src/androidTest`.
- `sdk-okhttp/`: an optional module, published separately, that lets apps use OkHttp.
- `javasample/`: the example app (Java).
- `fastlane/`, `scripts/`, `.github/`: example-app build and upload, docs deployment, and CI.

## Where to look

- [README.md](README.md): what the SDK is, and links to the getting-started guide and the API reference.
- [CONTRIBUTING.md](CONTRIBUTING.md): how to release.
- [CHANGELOG.md](CHANGELOG.md): written with the `write-changelog` skill.
- [javasample/README.md](javasample/README.md): running the example app against an Authgear server.
- `Makefile`: the build, docs and example-app commands. Use its targets where one exists rather than calling `./gradlew` or `fastlane` directly.
- `.github/workflows/*.yaml` and the actions they use: what CI runs. They are the source of truth for the checks a change must pass.
- The Gradle build files and `gradle.properties`: toolchain, SDK levels, JVM target and dependency versions.
- `docs/specs/` in authgear-server: the server's spec for wire formats, including the WebView bridge messages.

## Commands

- Gradle comes from `./gradlew`; you need a JDK and an Android SDK (`ANDROID_HOME`, or `sdk.dir` in `local.properties`). Ruby and `bundle install` are needed only for fastlane.
- `make sdk`, `make sdk-okhttp` and `make app` build the SDK, the OkHttp module and the example app (release).
- `make test` runs the JVM unit tests (`./gradlew :sdk:testDebugUnitTest`), as CI does; to run a subset, add `--tests '<fully qualified class>'` or `--tests '<fully qualified class>.<method>'` (wildcards allowed) to the Gradle command.
- `./gradlew :sdk:connectedDebugAndroidTest` runs the instrumented tests; it needs a device or emulator.
- `make docs` builds the Dokka API reference from KDoc.
- To run the example app, copy `local.properties.example` to `local.properties`, then install a debug variant with `./gradlew :javasample:install<Flavor>Debug`.
- CI jobs that sign and upload the example app, or publish to Maven Central, need secrets; they cannot run locally or from a fork.
- No formatter or linter is configured. Follow `kotlin.code.style=official` (`gradle.properties`) and the style of the surrounding file.

## Working rules

- Preserve user changes. Do not revert unrelated edits.
- Keep changes small and targeted.
- Prefer existing local patterns over inventing new ones.
- Keep comments short. Explain *why*, not *what*, and match the comment density of the surrounding file. Longer rationale belongs in the commit message.
- Reuse skills for repeatable workflows.
- Run `./gradlew :sdk:testDebugUnitTest` after every change to the SDK or its tests, starting with `--tests '<the test class you touched>'`.
- If you change code, run the narrowest relevant compile or test task first (e.g. `./gradlew :sdk:compileReleaseKotlin`, or `./gradlew :sdk:testDebugUnitTest --tests '...'`), then what CI runs. A change is done only when every CI check that the change affects passes locally.
- A mistake the developer must fix in their code, such as passing a value a method cannot accept, fails with `AuthgearException`, whose message says what is wrong and how to fix it (as `requireIsInitialized` and "Call refreshIDToken first" do). Add an exception class only for a condition the app can catch at runtime and handle.
- Never silently drop an exception. Pick one of three on purpose:
  - **The call should fail:** throw, or pass it to the listener's failure callback on the caller's `Handler`.
  - **The call should carry on:** log it with `Log.w(LOGTAG, "...", e)` and continue.
  - **An exception is expected:** catch that one type and let everything else through. Do not catch `Throwable`/`Exception` to return `null` unless that is the function's documented contract.
- Never hard-code a string literal that is already defined as a constant or enum (grant types, bridge message types, storage keys): use `GrantType.REFRESH_TOKEN`, not `"refresh_token"`. Reuse an existing list or helper instead of copying it.

### Unit tests for integration code

Integration code is whatever builds or reads what crosses a boundary: the authorization URL, token and other request bodies sent to the server, responses and redirect URLs read back, bridge messages exchanged with AuthUI, and URLs exchanged with other apps (app2app). A mistake there compiles, passes review and only shows when the server or the other side disagrees, so it gets a unit test.

- **When you add or change an option, a parameter or a message, add or update a test that pins the exact wire format.** Set the option and assert the whole query or body the other side receives (`assertEquals` on the map), not just that the new parameter is present, so an extra or dropped parameter fails too.
- **Read it the way the other side reads it.** Decode with the server's rules (in a query, `+` is a space and then percent-escapes are decoded, as in Go's `url.ParseQuery`), and use values with `+`, `&`, `=`, `%`, `#`, spaces and non-ASCII where a value comes from the app or the user.
- **Test what a public call sends over HTTP.** Drive the public API with a fake `HTTPClient` and assert the URL, method, query and body of each request it sends, and what is decoded from the response. Fake only the transport and what the JVM cannot provide (the Android Keystore, through an `internal` seam), and keep everything between the public call and the transport real; Robolectric provides the Android framework classes. Build `Authgear` with `testAuthgear(...)` (`sdk/src/test/java/com/oursky/authgear/TestAuthgear.kt`), which returns it with its fake `HTTPClient` and in-memory fakes; when a test needs more from a fake, extend that helper rather than copying fakes into the test. A test of a pure builder function can cover its edge cases, but does not replace this test.
- **Take the expected values from the spec.** Copy parameter names and values from the server spec (`docs/specs/` in authgear-server, or the server code that reads them) into the test rather than from the SDK constant under test, so a typo in the SDK fails the test. This is the one place where restating a constant as a literal is intended.
- **A known bug stays visible.** If a test exposes a bug you are not fixing in the same change, keep the correct assertion in a test of its own marked `@Test(expected = AssertionError::class)` with a `// Known bug: <what is wrong>` comment, and mention it in the PR. When the bug is fixed, that test fails and the `expected` must be removed.

### SDK rules

- **The public API is a contract.** Everything not marked `internal` or `private` in `com.oursky.authgear` (and `sdk-okhttp`) ships to apps. Make new helpers `internal`. Additive changes are minor releases; removing, renaming or changing a public signature (including adding a method to a public interface that apps implement) is breaking and needs a major version and a CHANGELOG entry under `### Breaking`. Prefer `@Deprecated` with a replacement over removal. Adding an `enum class` entry, or a subclass of an `abstract class` documented as open such as `AuthflowData`, is additive too, although a `when` that lists every one needs a new branch to compile. It is breaking only if existing code then behaves differently, such as the SDK returning the new value where it returned another known one. An `enum class` decoded from the server has an `UNKNOWN` entry; a value an older SDK decoded as `UNKNOWN` may arrive as the new entry after an upgrade, and its KDoc says so.
- **Java callers are first-class.** The example app is Java. Public functions with default arguments carry `@JvmOverloads`, and options classes are `data class … @JvmOverloads constructor(…)`. Add new optional parameters at the **end** so existing positional and Java calls keep compiling.
- **Every async method has two forms:** a `@MainThread` method taking a listener and a `Handler` (defaulting to the main looper) that runs the work off the main thread and posts the result through that handler, and a `suspend fun Authgear.xxx` extension. Add both, with KDoc on the listener form and `@see` on the extension, and the same annotations (`@ExperimentalAuthgearApi`, `@RequiresApi`) on both.
- **Experimental API** is marked `@ExperimentalAuthgearApi` (opt-in); it may change without a major bump.
- **Compatibility floors.** The library declares no `minSdk`: guard newer platform APIs with `Build.VERSION.SDK_INT` checks or `@RequiresApi`. Do not adopt a dependency that needs a newer Kotlin, `compileSdk` or JVM target than the SDK builds with unless raising that floor is part of the change. A raise that apps must follow goes in the CHANGELOG under `### Changed` when such a raise is common practice; dropping an install method is always `### Breaking` (see `write-changelog`).
- **Before touching the encrypted storage or its crypto dependencies, read every `NOTE(backup)` comment.** The backup-restore recovery depends on the exact exceptions those libraries throw.
- **No secrets in logs or errors.** Never log or put into an exception message an access/refresh/ID token, app session token, code verifier, authorization code, device secret or private key. Log only fixed messages.
- **WebView bridge origins are a security boundary.** The bridge answers only main-frame messages from the endpoint's origin and allowed origins (`https`, or `http` on localhost); passkey requests must check `rpId` against the page. Keep these checks, and their tests, when changing the bridge.
- **Broadcasts stay inside the app:** result intents are restricted to the app's own package, and receivers are registered as not exported where the platform supports it.
- **Platform parity.** Cross-SDK features (e.g. `resource`/`scopes`, the WebView bridge) are implemented in authgear-sdk-ios, authgear-sdk-js and authgear-sdk-flutter too; the Flutter plugin has its own Kotlin code for Android. When changing shared behaviour, match the server's spec, keep names and semantics aligned, and mention the sibling follow-up in the PR.
- **The spec decides the public names and behaviour.** A feature that has a spec (`docs/specs/` in authgear-server) takes its method and type names, signatures, defaults, errors and behaviour from it. The only adaptation made without asking is the casing of a name and the language's own form of a call (a listener plus a `suspend` function). Any other difference, such as a renamed method, a method on a different type, a changed default or a different error, needs the user's decision first, and the PR says so. Use the name the sibling SDKs use for the same thing.
- **Keep the example app compiling.** When public API changes, update `javasample`, and add example UI for new options where useful.
- **The example app does not throw SDK errors.** It is an app, not the SDK. Where its own code must signal a failure or a user cancel (for example around a platform API such as Credential Manager), it uses its own exception type, and its error display recognises that type. It still catches and shows the SDK's errors.
- **CHANGELOG:** record every change an app can notice under `## Unreleased`, in the same commit as the change, following the `write-changelog` skill (when an entry is needed, what is breaking, wording, format). Describe the effect for app developers; do not include Linear refs (readers cannot open them). A new API made of many methods is one entry with a nested list of its public methods, and a new dependency is listed by name and version only (see `write-changelog`). Internal refactors and example-app-only changes do not go there.

## Skills

- `update-deps`: audit and update the RubyGems (fastlane) dependencies (user-invoked). Gradle dependencies are out of scope.
- `write-changelog`: **use for every change an app can notice**, and when cutting a release.
- `review-pr`: **mandatory before marking any code change complete** (see Verification), also usable on demand for "review this PR/branch".

## Git workflow

- `authgear` is the upstream remote (`authgear/authgear-sdk-android`); `origin` is your personal fork. Branch off the latest `authgear/main`, push to `origin`, and open the PR from your fork against `authgear/authgear-sdk-android:main`.
- Commit subjects are **imperative, present-tense, no trailing period**, usually without a prefix: `Keep the WebView activity on rotation`. Prefixes such as `doc:`, `example:` or `ci:` are occasional; `[API Breaking]` marks a breaking change.
- In the body, explain why and any trade-off in plain prose; add `ref DEV-XXXX` when the work has a Linear ticket.
- PRs are **merged with a merge commit**, not squashed, and the merge commit's subject is the PR title plus ` #N`. So keep every commit atomic and self-describing, and write the PR title in the same style as a commit subject.

## Release

Versions are git tags in bare semver (no `v`); pushing a tag to `authgear` publishes that version to Maven Central, and there is no version file. Follow [CONTRIBUTING.md](CONTRIBUTING.md) and `write-changelog`.

## Verification

- Kotlin, Java, Gradle or manifest changes: the narrowest `./gradlew` compile or test task first, then what `.github/workflows/*.yaml` runs for what you touched.
- Code covered by the JVM unit tests: `./gradlew :sdk:testDebugUnitTest`. Instrumented tests need an emulator; say so if you could not run them.
- Gemfile changes: `make ruby-audit`.
- Integration code changes: a test of the public call in the same diff that asserts what it sends over HTTP and fails without the change.
- Public API changes: additive (or recorded as breaking), Java-callable, both listener and `suspend` forms, and `make app` and `make docs` still pass.
- Changes an app can notice: a CHANGELOG entry under `## Unreleased`, written per `write-changelog` (under `### Breaking` if an app that works today can stop building or behave differently).
- **Before marking any code change complete, run the `review-pr` skill on the diff and resolve every Bugs/Security/Performance/Code quality finding it reports** (or say why a finding is a false positive). `review-pr` also runs the CI-equivalent commands; a change is not complete until they pass, not just until the code "looks right".

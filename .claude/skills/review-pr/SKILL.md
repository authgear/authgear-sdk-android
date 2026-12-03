---
name: review-pr
description: Produce a structured code review report for the current branch's PR (purpose, API interface changes, code quality, bugs, behavior changes, security, performance), with a mandatory second verification pass. Use when the user asks "what does this PR do", "review this branch/PR", or asks to confirm/double-check review findings and look for more issues.
argument-hint: "[remote/branch to compare against, defaults to upstream main]"
---

Produce a code review report for the commits on the current branch that are not yet on the upstream main branch. This skill has three phases: scoping, an initial report, and a mandatory verification pass that re-derives every finding with an objective check (not re-reading the same code and nodding along).

## Phase 1: Scope the PR correctly

Do NOT assume the local `main` branch is up to date. Establish the true upstream base first:

1. Run `git remote -v` and identify the canonical upstream remote (the one pointing at `authgear/authgear-sdk-android`, conventionally named `authgear`; `origin` is usually the user's fork). Ask the user if it is ambiguous or absent.
2. `git fetch <upstream-remote> main --quiet`
3. `git merge-base HEAD <upstream-remote>/main`: this is the true base, regardless of what local `main` points at.
4. `git log --oneline <base>..HEAD` to enumerate exactly the commits in scope. Sanity-check the list against `git log --oneline -5`; if the top commits don't match what the user expects, stop and re-check the remote/branch choice.
5. `git diff --stat <base>..HEAD`, then `git show --stat <commit>` for each commit from step 4, to get the true per-commit file list. Upstream merges into the branch can drag in unrelated files; don't let them inflate the scope.

## Phase 2: Write the report

Structure the report under these seven headings. Base every claim on an actual diff read (`git show <commit>`, `git diff <base>..HEAD -- <path>`), not on commit message text alone.

### Give every finding an ID and a name

Every finding under **Code quality**, **Bugs**, **Behavior changes**, **Security** and **Performance** gets an ID, a severity, and a short name.

Format: `**<ID> (<severity>) — <short name>**`, then the body.

| Heading | ID prefix | Example |
|---|---|---|
| Code quality issues | `Q` | `**Q3 (low) — Comment contradicts the code**` |
| Bugs | `B` | `**B1 (high) — Listener called off the caller's Handler**` |
| Behavior changes | `BC` | `**BC2 (medium) — WebView no longer reloads on rotation**` |
| Security issues | `S` | `**S1 (high) — Bridge installed for any http origin**` |
| Performance issues | `P` | `**P1 (medium) — OIDC configuration fetched on every call**` |

Severity is `high` / `medium` / `low`. Number within each heading, most severe first. The name is a noun phrase naming the defect, not the fix; it is what the user will type back ("fix Q3", "BC2 is intended").

### Classifying a finding: bug vs. behavior change vs. code quality

Decide by **what the change does to the app developer or end user**, not by how the code looks.

- **Bug**: a wrong result nobody chose. An exception where a value was expected, a session not cleared, a listener never called, two code paths disagreeing about the same value. **Anything observable and unintended is a bug, never code quality.**
- **Behavior change**: the diff deliberately changes what apps or users get. A new default, a request that is now refused, a parameter now always sent, an activity that now handles config changes itself, a raised `compileSdk`. The author may answer "accepted as intended"; state the consequence and let them decide.
- **Code quality**: no observable effect. Readability, dead code, duplication, a misleading comment or KDoc, an inconsistent-but-equivalent idiom.

When a finding could be two of these, file it under the more user-facing one (Bug > Behavior change > Code quality) and say in one clause why.

1. **Major purpose**: 3-6 sentences on what the commits accomplish and why, grouped by theme if they span several concerns.

2. **API interface changes**: enumerate concretely, and say whether each is additive or breaking:
   - Public Kotlin API: anything not `internal`/`private` in `com.oursky.authgear` (and `com.oursky.authgear.okhttp`). New/changed methods on `Authgear`, `*Options` classes, listener interfaces (`On*Listener`), `AuthgearDelegate`, `UIImplementation`, `TokenStorage`, `HTTPClient`, exceptions, enums.
   - Source vs binary compatibility for Kotlin **and Java** callers: a parameter inserted before existing ones in a `@JvmOverloads` function or `data class … @JvmOverloads constructor` changes the generated overloads and the `componentN`/`copy` order; a new abstract method on a public interface breaks implementers (`AuthgearDelegate.onSessionStateChanged` gaining `error` was a breaking 4.0.0 change); a public `var` becoming `val`; a missing `@JvmOverloads` on a new function with defaults (Java must pass every argument).
   - Both forms present: a new async method needs the `@MainThread` listener + `Handler` form and the `suspend fun Authgear.xxx` extension in `Authgear.kt`, with matching `@ExperimentalAuthgearApi` / `@RequiresApi` annotations on both.
   - Something new that should have been `internal` (a helper leaking into the public API and the Dokka reference).
   - Breaking changes need a major version and an entry under `### Breaking` in `CHANGELOG.md`; a deprecation should use `@Deprecated` with a replacement message (as `Page.IDENTITY`). Check `CHANGELOG.md` against the `write-changelog` skill: a change an app can notice with no entry under `## Unreleased`, a breaking change outside `### Breaking`, a hard-wrapped entry, or an entry that misdescribes the change, says what did not change, or carries a Linear ref is a finding here. An entry that claims something the code doesn't do is a Bug.
   - Wire protocol: new/changed authorization or token request parameters (`oauth/OidcAuthenticationRequest.kt`, `oauth/OidcTokenRequest.kt`), new `GrantType`s, new `window.authgearBridge` messages. The bridge must match `authgear-server/docs/specs/internal/webview-bridge.md`.
   - Dependency changes in `sdk/build.gradle.kts` / `sdk-okhttp/build.gradle.kts`: they are transitive for apps. Check AAR metadata (`minCompileSdk`), required Kotlin version (the SDK compiles with Kotlin 1.9.23), and whether `security-crypto`/`tink-android` moved (read every `NOTE(backup)`).
   - Sibling SDK parity: for a cross-SDK feature (`resource`/`scopes`, the WebView bridge, App2App, DPoP), check whether `authgear-sdk-ios`, `authgear-sdk-js`, and `authgear-sdk-flutter` (which has its own Kotlin under `android/`) need the same change, and list it as a follow-up.

3. **Code quality issues**: look for:
   - Style inconsistent with the file (there is no formatter in this repo; `kotlin.code.style=official`): import style, trailing commas, comment density.
   - Dead or unreachable code introduced by the diff (a `when` branch that can't match, an unused parameter, a `TAG` that is never used).
   - Literals restating an existing constant or enum: `"refresh_token"` where `GrantType.REFRESH_TOKEN` exists, `"credentials.get"` where `BridgeMessageType.CREDENTIALS_GET` exists, a storage key outside `PersistentContainerStorage`'s keys. Check with `git grep -n '"<literal>"' -- '*.kt'`. File it under Bugs if the copy already disagrees with the original.
   - Duplicated logic that the Flutter plugin or another file already has diverging copies of: note it if the diff makes the copies disagree.
   - KDoc that misdescribes the code, or a public API with no KDoc (it ships in the Dokka reference).
   - Missing or weakened tests: logic that is testable on the JVM (parsing, encoding, origin/rpId checks, option-to-request mapping) without a test in `sdk/src/test`.
   - Regressions in refactors: a check (`requireIsInitialized()`, `requireMinimumBiometricAPILevel()`, an origin filter) that existed on the old path and is missing on the new one.

   Before filing anything here, ask what an app developer or user would see. If there is a symptom, it is a Bug.

4. **Bugs**: trace actual runtime behavior. Prioritize:
   - **Threading**: a listener invoked directly instead of via `handler.post`; blocking I/O on the main thread (a new public method not launched on `scope`/`Dispatchers.IO`, or a `suspend` extension missing `withContext(Dispatchers.IO)` where its siblings have it); shared state in `AuthgearCore` mutated outside `synchronized(this)`; the single-flight refresh in `refreshAccessTokenIfNeeded` bypassed.
   - **Coroutines and cancellation**: catching `Throwable`/`Exception` around a suspend call swallows `CancellationException`; a coroutine launched on a scope that outlives its activity; a pending job not cancelled on navigation or `onDestroy` (see `WebViewBridge.cancelPending`).
   - **Activity lifecycle and leaks**: holding an `Activity` or `View` in a long-lived object (the `Authgear` instance lives for the app); a `BroadcastReceiver` not unregistered on every path; state lost on recreation (rotation, process death) when the activity does not save it; `launchMode="singleTask"` assumptions.
   - **Swallowed errors**: every `catch` the diff adds. It must fail (throw or call `on…Failed`), log and carry on (`Log.w(LOGTAG, …, e)`), or catch only the expected type. A bare `catch (e: Exception) { return null }` or `e.printStackTrace()` alone is a finding unless `null` is the documented contract.
   - **Session state**: errors that should clear the session (`invalid_grant`, `invalid_dpop_proof` through `handleInvalidGrantError`) and are not, or are cleared when they shouldn't be; `AuthgearDelegate.onSessionStateChanged` not called, or called with the wrong `SessionStateChangeReason`.
   - **Null-safety**: new `!!` on values that can be null (server responses, intent extras, `Uri.getQueryParameter`), platform types from Java APIs treated as non-null.
   - **API level**: a newer platform API called without a `Build.VERSION.SDK_INT` check or `@RequiresApi` (the library declares no `minSdk`).
   - **Encoding**: query vs form encoding (`net/QueryParameter.kt` uses `%20`, `net/FormData.kt` uses `+`; see `EncodingTest.kt`).
   - **Defaults**: `resource`/`scopes` defaults from `configure` applied where they must not be (biometric setup, the app2app request handled by the authenticated app) or not applied where they must.

   For each bug, state the concrete failure scenario (inputs/state, then wrong output).

5. **Behavior changes**: what the diff changes for app developers or end users, where the change looks deliberate. Include the heading even for pure refactors and say behavior is unchanged. Look for: new or changed request parameters; requests now refused; a moved default; UI changes in `CustomTabsUIImplementation`/`WebKitWebViewActivity`; a new dependency that raises `compileSdk` or changes the merged manifest (permissions, activities, `exported`). For each, state before, then after, and the consequence for an app upgrading. Then stop; do not argue the design.

6. **Security issues**: check every changed flow for:
   - **Token and secret handling**: refresh token, access token, ID token, app session token, code verifier, authorization code, device secret and private keys must never be logged, put in an exception message, placed in a URL other than where the protocol requires (`login_hint` for app session tokens), or stored outside `TokenStorage`/`ContainerStorage`/`InterAppSharedStorage` (EncryptedSharedPreferences) and AndroidKeyStore (`data/key/KeyRepoKeystore.kt`).
   - **PKCE and redirect handling**: a verifier generated per request (`generateCodeVerifier`) and sent with the code; the redirect URI used for the token request derived from the actual redirect; `error`/`cancel` handled before `code` (`finishAuthorization`).
   - **WebView and bridge**: `window.authgearBridge` is installed only for the endpoint's origin and `bridgeAllowedOrigins` that pass `isBridgeAllowedOrigin` (https, or http with host localhost); messages only from the main frame; passkey `rpId` checked with `isRpIdAllowed`; a reply dropped if the page navigated away. Flag any `addJavascriptInterface`, widened origin rules, file access settings, or `javaScriptEnabled` on a WebView that loads untrusted pages.
   - **Intents and broadcasts**: result broadcasts must call `setPackage(packageName)`; receivers use `RECEIVER_NOT_EXPORTED` on API 33+; new activities stay `exported="false"` unless they must receive external intents, and then validate the data.
   - **App2App**: `verifyAppIntegrityByUri` in `app2app/App2App.kt` (Digital Asset Links `handle_all_urls` entry plus signing-certificate SHA-256 match) is not weakened or skipped.
   - **Biometric**: the key built in `Biometric.kt` keeps `setUserAuthenticationRequired(true)` (and `setUserAuthenticationParameters(0, …)` on API 30+, `setInvalidatedByBiometricEnrollment` as configured); a change that relaxes these lets the key sign without the user.
   - **Dependencies**: new or bumped dependencies with known CVEs.
   - State explicitly when a check produced no findings rather than omitting the section.

7. **Performance issues**: repeated network round trips where a cached value exists (`OAuthRepoHttp.getOidcConfiguration` caches the discovery document; don't bypass it); work on the main thread; new per-call `Handler`/`CoroutineScope` allocations in hot paths; unbounded retries or refresh loops; large objects kept alive by a singleton.

## Phase 3: Verification pass (mandatory, do not skip)

Re-derive every reported bug, security issue and objective quality issue with an independent check; do not just re-read the code.

- **CI parity (mandatory)**: run what `.github/actions/test/action.yaml` runs (the `test` job of `ci.yaml` and `maven.yaml`) and quote the real output:
  - `make sdk`, `make sdk-okhttp`, `make app` for any Kotlin, Java, Gradle or manifest change.
  - `make docs` when public signatures or KDoc changed (CI's `gh-pages` job).
  - `./gradlew :sdk:testDebugUnitTest` when `sdk/src/test` covers the touched code (not in CI, but cheap).
  - Instrumented tests (`./gradlew :sdk:connectedDebugAndroidTest`) and the fastlane `app`/`app2` jobs need an emulator or signing secrets; if you cannot run them, say so in the report instead of claiming they passed.
  - If a command fails, fix it and re-run before reporting the PR as clean. Note failures that also occur on `<base>` as pre-existing.
- **API compatibility claims**: show the old and new signature side by side (`git show <base>:<path>` vs the working file). For a Java-compat claim, cite the `@JvmOverloads` (or its absence) and the parameter position; confirm `javasample` still compiles with `make app`.
- **Threading claims**: cite the line that calls the listener and whether it is inside `handler.post`, and the dispatcher the call runs on.
- **Swallowed-error claims**: cite the `catch` line and the type it catches, and whether a `CancellationException` can reach it.
- **Security claims**: cite the exact line that logs or stores the secret, or the origin/intent check that was removed, next to the sibling code that does it correctly.
- **Logic claims** (encoding, origin matching, option-to-request mapping): reproduce with a throwaway JVM unit test in `sdk/src/test`, run it with `./gradlew :sdk:testDebugUnitTest --tests '<class>'`, quote the output, then delete the test.
- **Behavior-change claims**: show the before (`git show <base>:<path>`) and the after side by side.
- **Every `file:line` citation**: re-derive it against the file on disk after the report is drafted, and quote the line's text beside the number. `grep -n '<the exact text>' <file>` is the check; if the text is gone, the finding is stale.
- **Classification check**: re-read each finding's heading against the classification rule. Watch for an observable wrong result filed under Code quality, and a deliberate redesign filed under Bugs. Moving a finding at this stage is normal.
- **Scope re-check**: re-check `git diff --stat` against `git show --stat` per commit so that no claim is about upstream's unrelated churn.

While verifying, spend one pass on files the PR touched but you have not fully read (compare the per-commit `--stat` from Phase 1 with what you opened).

## Output format

- The seven Phase 2 headings, each finding with its `<ID> (<severity>) — <name>` label and a `file:line` reference. Include Behavior changes, Security and Performance even when empty, and say none were found.
- Quote the cited line's text next to the first `file:line` of each finding.
- The CI-parity commands run and their outcome, and any that could not be run and why.
- Follow-ups outside this repo (sibling SDK parity, server spec, docs site) as a short list.
- For a follow-up verification request: original claim, verification method, outcome (confirmed / refined / retracted), keeping each finding's original ID. Then any new issues, numbered after the existing ones.
- Close with what blocks merge and what does not, by ID.
- Keep prose tight: this is a report to act on, not an essay.

---
name: write-changelog
description: Decide whether a change needs a CHANGELOG.md entry, and write it in this repo's format; stamp the Unreleased section when cutting a release. Use for every change an app developer could notice (public API, behavior, build requirements, new dependencies), when asked to update the changelog or record a breaking change, and when preparing a release.
---

# Write Changelog

`CHANGELOG.md` is written by hand, one entry at a time, **in the same commit as the change it describes**, not in bulk before a release. Its reader is an app developer deciding whether to upgrade `com.authgear:android-sdk` and what to do when they do.

## When to add an entry

Add one when an app using the SDK can notice the change:

- a public API added, changed, deprecated or removed (anything not `internal`/`private` in `com.oursky.authgear`, including `sdk-okhttp`)
- a behavior change: what a method returns or throws, when the session is cleared, what the WebView shows, which thread a listener is called on
- a bug fix an app could have observed
- a new or bumped dependency that apps inherit, or that raises what apps need to build (`compileSdk`, Kotlin, JDK, desugaring)
- a change to how the SDK is installed or distributed (an artifact, a repository it is published to)
- a security fix

Do **not** add one for internal refactors, tests, CI, fastlane, the Ruby `Gemfile.lock`, docs typos, or changes only to `javasample`. Effort spent is not a reason for an entry: if no app can observe it, it does not belong here.

If a later change in the same release cycle changes something already under `## Unreleased`, **edit that bullet** so it describes the net effect. Do not append a second bullet that corrects the first.

## What to write

Write for someone reading the file once, quickly, right before upgrading.

- Say what changed for the app, and what the app must do about it, if anything. Name the public API (e.g. `AuthenticateOptions.resource`).
- State only what changed. Never write that something did *not* change.
- Leave out how the work was done or verified, internal class names, and commit or PR history.
- No Linear refs (`ref DEV-XXXX`): readers cannot open them. Leave the file's header notes and released entries as they are.
- A new dependency apps inherit: name it with its version (`group:artifact` X.Y.Z). Do not say what the SDK uses it for.
- A new API made of many methods, such as a new feature with its own entry point: one bullet that names the feature, then a nested list of its public methods and types, one per line, as `Type.method()`. Do not describe each one; the API reference does. Say only what an app must know before it can use them, such as a server version it needs.
- A security-relevant option: say what it lets in and how to use it safely ("list only origins you control").
- One bullet per line: never hard-wrap. Keep each bullet to a few sentences.

### What counts as breaking

A change is breaking when an app that builds and works today can fail to build, or behave differently, after upgrading without changing its own code:

- a public class, method, parameter or property removed or renamed, or its type or signature changed (including an interface method an app overrides)
- a required parameter added, or a new optional one inserted before existing ones (it breaks positional and Java calls)
- a changed default, or stricter validation of input that was accepted
- a removed install method or distribution channel apps use (an artifact no longer published, a repository the SDK no longer ships to)

**A new enum entry is not breaking.** It goes under `### Added`, although a `when` that lists every value needs a new branch to compile: no existing code behaves differently, and the fix is one line. It is breaking only if existing code then behaves differently, such as the SDK returning the new value where it returned another known one. A value that arrived as `UNKNOWN` may arrive as the new entry; that is not breaking. The same holds for a new subclass of an `abstract class` documented as open.

**Raised minimum versions** (`compileSdk`, Android API level, Kotlin, JDK) can go under `### Changed` in a minor release when raising them is common practice, as when an AndroidX dependency requires a newer `compileSdk`. Give the new value and why apps must follow. Use `### Breaking` only when the raise is unusual for the ecosystem.

Put each breaking change under `### Breaking`, and not also under another category (a removed install method is not `Removed`). Say what to do: "implementations that override it must be updated". A breaking entry means the next release is a major version. Prefer deprecating with `@Deprecated` and a replacement first, and record that under `Deprecated`.

### Changes shared with the sibling SDKs

When the same feature lands in authgear-sdk-ios, authgear-sdk-flutter or authgear-sdk-js, reuse the wording of the entry already written there where it fits, adjusted to this SDK's API names.

## Format

[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), as the file's header says:

```markdown
## Unreleased

### Breaking

- `AuthgearDelegate.onSessionStateChanged` now takes an additional `error: Throwable?` parameter, so implementations that override it must be updated.

### Added

- `AuthenticateOptions.resource` is an optional `resource` (RFC 8707 resource indicator). Access tokens of the resulting session, including refreshed ones, have `aud` set to that resource URI.
```

- `## Unreleased` (no brackets, no link, no date) holds unreleased changes and sits directly under the header paragraph. If it is missing (right after a release), add it back above the latest version.
- A released version is `## [X.Y.Z](https://github.com/authgear/authgear-sdk-android/compare/PREVIOUS...X.Y.Z) (YYYY-MM-DD)`, where `PREVIOUS` is the tag of the release below it, e.g. `## [4.1.0](https://github.com/authgear/authgear-sdk-android/compare/4.0.0...4.1.0) (2026-11-11)`.
- Categories, in this order, only when they have entries: `### Breaking`, `### Added`, `### Changed`, `### Deprecated`, `### Removed`, `### Fixed`, `### Security`. No empty headings, and no other names (not `Breaking changes`, not a `**Breaking:**` prefix).
- Each bullet is `- ` followed by the whole entry on one line. Do not hard-wrap any line in the file.

## Cutting a release

Only when asked to prepare a release (see [CONTRIBUTING.md](../../../CONTRIBUTING.md)):

1. Pick the version from `## Unreleased`: any `### Breaking` entry → major; otherwise `Added` or `Deprecated` → minor; only `Fixed`/`Security` → patch.
2. Rename `## Unreleased` to `## [X.Y.Z](https://github.com/authgear/authgear-sdk-android/compare/PREVIOUS...X.Y.Z) (YYYY-MM-DD)` with today's date and the previous release's tag (`git tag --sort=-creatordate` on `authgear`). Do not add an empty `## Unreleased` in the same commit; the next change adds it.
3. Commit as `Release X.Y.Z` and open the PR from your fork against `authgear/authgear-sdk-android:main`.
4. After merge, the tag (bare semver, no `v`) is pushed to `authgear`, and the tag push publishes it to Maven Central. The version is not stored in any file. Do not tag or push tags unless asked.

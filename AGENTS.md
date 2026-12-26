# AGENTS.md

Guidance for AI coding agents working on this project. It follows the conventions of Inkwell.

## Principles

1. **Shared core first.** Wire formats, models, facets, deduplication, vote tally and thread assembly are written in Kotlin in `shared/`. iOS calls them through thin wrappers in `iOS/Needle/SharedKMP.swift`; Android calls them directly. Only platform UI, secure storage and system integration stay native.
2. **Platform fidelity.** SwiftUI on iOS and Material 3 on Android, each following its own conventions.
3. **Honest stubs.** Anything unimplemented says so in the UI or returns an error. Never fake success.
4. **Secrets.** Sign-in is OAuth with DPoP, never an app password. Tokens, DPoP keys and PKCE state live only in the Keychain or Android Keystore.
5. **Protocol truth.** Check lexicons against the authority repo, not memory. Record what is unverified in `docs/ARCHITECTURE.md`.
6. **Untrusted records.** Decode tolerantly, check that references stay inside their circle, and only follow web links.
7. **No writes to real circles in tests.** `celtic-languages.redth.at` and `news.redth.at` are read-only references. Tests use hand-written fixtures and no network. The one exception is the opt-in harness in [docs/AIAB.md](docs/AIAB.md), which reaches a local sandbox only and never uses a real account or credential. `:shared:readCircle` is a manual, anonymous read that prints counts only. Do not commit other people's posts.
8. **Small files**, one responsibility each, under about 400 lines.

Copy is British English, without em dashes.

Needle is early alpha. Keep the notice in the README, the docs, the website and the banner above every app screen, and promise no stability anywhere, until Ewan says otherwise.

## Checks

Any change under `shared/` needs `./gradlew :shared:jvmTest` from `Android/`, and a rebuilt XCFramework before an iOS build means anything. See the README for the other builds.

After editing `iOS/project.yml`, run `xcodegen generate` in `iOS/` and commit the project.

Build incrementally, using compile and build caching so only what changed is rebuilt. A failed step never restarts the whole build from scratch: fix that step and resume.

## Publishing

The source is public at [ewanc26/needle](https://github.com/ewanc26/needle). Deploying the website, publishing a package, cutting a release or distributing a build needs Ewan's say-so. Never force-push, and never commit credentials or a sandbox's `state/`.

## Commits

Conventional commits scoped by area, such as `feat(shared): tally votes`. Keep history linear and unrelated changes apart. Only Claude and Mistral may be credited as agents, with `Co-Authored-By: Claude <noreply@anthropic.com>` or `Co-Authored-By: Mistral Vibe <vibe@mistral.ai>`.

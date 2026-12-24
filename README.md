# Needle

> **Early alpha. Not ready for general use. Do not rely on it.**
>
> Needle is unfinished, and so is redthat, which is itself in early alpha. Features, data formats,
> lexicon handling and APIs may break or change without notice. Circles and posts may behave
> unexpectedly. There is no promise of stability or compatibility.

A native client for [redthat](https://redth.at), a community discussion site on AT Protocol, for iOS and Android. It is an independent project, not affiliated with redthat.

## Name

Needle is named for the thread. Redthat plays on the red thread, its discussions are threads, and its communities are circles. A needle pulls thread through cloth and joins pieces together, which felt right for a client built around following conversations in sewing circles.

**So far:** the shared core can read a public circle anonymously, count votes and assemble comment threads. Both apps can open a public circle by handle and show its posts and comments. They cannot sign in, vote or post. The shared core can build and send posts, comments and votes, but only the sandbox tests can sign in to use it.

| Directory | Purpose |
|-----------|---------|
| `shared/` | Kotlin Multiplatform core: identifiers, URIs, record decoding, facets, vote tally, thread assembly, anonymous circle reading, an internal write path |
| `iOS/` | SwiftUI app (read-only circle and thread screens) |
| `Android/` | Compose app (read-only circle and thread screens) and the only Gradle root |
| `website/` | SvelteKit placeholder and a draft of the OAuth client metadata |
| `tools/aiab/` | Loopback proxy into a local test network |
| `docs/` | [Architecture note and open questions](docs/ARCHITECTURE.md), [testing against a local network](docs/AIAB.md) |

## Building

Android needs `Android/local.properties` with `sdk.dir`, and JDK 17 or later.

```bash
cd Android
./gradlew :shared:jvmTest      # `./gradlew test` does not run these; sandbox tests skip, see docs/AIAB.md
./gradlew :shared:iosSimulatorArm64Test
./gradlew :shared:readCircle  # uses the network: reads the two reference circles
./gradlew :app:assembleDebug
./gradlew :shared:assembleNeedleSharedReleaseXCFramework
```

Build the XCFramework before opening the iOS project. It is not committed.

```bash
cd iOS
xcodebuild -project Needle.xcodeproj -scheme Needle \
  -destination 'generic/platform=iOS Simulator' build
```

```bash
cd website
pnpm install --frozen-lockfile && pnpm check && pnpm build
```

## Licence

[AGPL-3.0](LICENSE).

# Needle

A native client for [redthat](https://redth.at), a community discussion site on AT Protocol, for iOS and Android. It is an independent project, not affiliated with redthat.

**Status: scaffold.** The shared core can read a public circle anonymously, count votes and assemble comment threads. The apps do not use it yet, and cannot sign in.

| Directory | Purpose |
|-----------|---------|
| `shared/` | Kotlin Multiplatform core: identifiers, URIs, record decoding, facets, vote tally, thread assembly, anonymous circle reading |
| `iOS/` | SwiftUI app (placeholder screen) |
| `Android/` | Compose app (placeholder screen) and the only Gradle root |
| `website/` | SvelteKit placeholder and a draft of the OAuth client metadata |
| `docs/` | [Architecture note and open questions](docs/ARCHITECTURE.md) |

## Building

Android needs `Android/local.properties` with `sdk.dir`, and JDK 17 or later.

```bash
cd Android
./gradlew :shared:jvmTest      # `./gradlew test` does not run these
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

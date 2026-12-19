# iOS app shell

The iOS app is the Kotlin `shared` module — every screen, game and rule — in a
thin SwiftUI wrapper. Nothing here but the wrapper: `ContentView.swift` hosts
`MainViewControllerKt.MainViewController()` (from
`shared/src/iosMain/kotlin/org/prolibertate/games/MainViewController.kt`) and
lets Compose draw edge to edge.

## Building

Needs a Mac with Xcode 16, a JDK 17 and [XcodeGen](https://github.com/yonaskolb/XcodeGen)
(`brew install xcodegen`). The Xcode project is generated, not committed:

```
cd iosApp
xcodegen generate
open iosApp.xcodeproj
```

Building the `ProLibertateGames` scheme runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode`
first, which compiles the Kotlin code into a static `Shared.framework` under
`shared/build/xcode-frameworks/` and copies the Compose resources into the app.
The game sounds come straight from `shared/src/commonAudio/raw/` and land in
the bundle under `raw/`, where `IosSoundPlayer` looks for them.

For an unsigned device build, as CI makes it:

```
xcodebuild -project iosApp/iosApp.xcodeproj -scheme ProLibertateGames \
  -sdk iphoneos -configuration Release CODE_SIGNING_ALLOWED=NO build
```

## Channels

A local build is a dev build, as the Gradle build treats an unset `PLG_CHANNEL`:
bundle id `org.prolibertate.games.dev`, name *PLG DEV*, the green icon.
`.github/workflows/ios.yml` overrides `PLG_BUNDLE_SUFFIX`, `PLG_DISPLAY_NAME`
and `ASSETCATALOG_COMPILER_APPICON_NAME` for a production build, and sets
`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` from the same version series
and run-number offset as the Android and desktop builds.

## Icons

`iosApp/Assets.xcassets/AppIcon*.appiconset/icon-1024.png` are rendered from
the Android launcher tartan and the crest by `scripts/make-app-icons.py`
(needs `rsvg-convert` and Pillow). Rerun it after changing either.

## Installing

The `.ipa` is unsigned. Sideload it with SideStore, AltStore or Sideloadly,
which sign it with your own Apple ID. The download page links the latest
build of each channel from the GitHub releases `ios-prod` and `ios-dev`.

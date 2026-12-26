# Working on this repo with Claude

The source of truth is **Gitea** (`git.wallacenet.ca/devadmin/ProLibertateGames`), but
**all packages are built on GitHub Actions**
(`github.com/adrianoftyriel/ProLibertateGames`, workflows in `.github/workflows/`).
Gitea only mirrors: a push to `dev` or `main` runs a tiny `mirror-github` job
(`ci.yml` / `release.yml`, secret `GH_MIRROR_TOKEN`) that pushes that branch to
GitHub. GitHub then builds Android, Linux, Windows and iOS, publishes to Cloudflare
R2 (desktop) and Pages (`apps.saskvalleytech.com/plg`; `plg.wallacenet.ca` is the
same Pages project) and syncs every package back into a Gitea Release for the
version tag (`.github/scripts/sync-gitea-release.sh`, secret `GITEA_TOKEN`). The
local workflow below was measured on the dev machine (`~/ProLibertateGames`).

## Build, test and lint locally

Gradle works on the dev machine. Two environment variables are required: the
default JDK is 25, which Gradle 8.14 cannot use, and the Android SDK lives in the
home directory.

```
export JAVA_HOME=/home/james/.local/share/mise/installs/java/temurin-17.0.21.1+2
export ANDROID_HOME=$HOME/android-sdk      # platform 34, build-tools 34.0.0
./gradlew :shared:testDebugUnitTest :shared:desktopTest :app:lintDebug :app:assembleDebug :desktop:stageLinuxLibs :desktop:stageWindowsLibs
```

The Katan tests run in seconds; a clean build takes a few minutes. Run the full
suite, lint, `assembleDebug`, and desktop staging before pushing: they are what CI runs.
To launch the desktop app locally, run `./gradlew :desktop:run`. There is
no KVM, so no emulator; the engine and the UI logic are covered by unit tests
(see `docs/UI-catan.md`).

## Desktop hosting (Cloudflare R2 one-time setup)

Android APKs (<25 MiB) are published to Cloudflare Pages (`apps.saskvalleytech.com/plg`
and `plg.wallacenet.ca`, one Pages project), while self-contained Linux (`.AppImage`)
and Windows (`.zip`) bundles (~45-65 MiB) are published to Cloudflare R2 and linked
from each channel's `latest.json`. These run on GitHub Actions, so the settings live
on GitHub:

1. Enable **R2** in the Cloudflare Dashboard and create a bucket named `plg-downloads` (or set GitHub Actions variable `PLG_R2_BUCKET`).
2. Expose the bucket publicly (custom domain `https://dl.saskvalleytech.com`), and set its base URL as GitHub Actions variable (or secret) `PLG_R2_PUBLIC_URL`.
3. Secrets `CLOUDFLARE_API_TOKEN` (R2 Object Storage: Edit plus Pages Edit) and `CLOUDFLARE_ACCOUNT_ID`.
4. For the Gitea release sync: secret `GITEA_TOKEN` (write:repository on Gitea); optional variables `GITEA_URL`, `GITEA_REPO`.

## Shipping: branch, PR, CI, merge

1. Branch from `dev`; before pushing, merge `origin/dev` in (it moves between
   sessions).
2. Plain `git push` has no credentials. Use the Gitea token as a one-off header:
   `git -c "http.extraheader=Authorization: token $(cat ~/.config/gitea/token)" push -u origin <branch>`.
3. Open the PR on Gitea with `POST /api/v1/repos/devadmin/ProLibertateGames/pulls`
   (same token, `Authorization: token ...`). Gitea runs no build on a PR; PR
   checks (build, unit tests, Android lint, iOS compile) run on GitHub only for
   branches that exist there, so verify locally with the Gradle command above
   before merging.
4. Merge with `POST .../pulls/N/merge {"Do":"merge"}`. The push to `dev` runs
   `ci.yml` on Gitea, whose `mirror-github` job pushes `dev` to GitHub; GitHub's
   `ci.yml` then builds, tests, lints, publishes the dev build (about 15 minutes)
   and syncs a Gitea prerelease. Follow it at
   `https://github.com/adrianoftyriel/ProLibertateGames/actions` (needs a GitHub
   login or `gh`), or watch `latest.json` change at
   `https://apps.saskvalleytech.com/plg/dev/latest.json`.

Build numbers are `GitHub run number + plgVersionRunOffset` (2000), above every
earlier Gitea build; see `gradle.properties`.

## Merging is a shipping action

Both long-lived branches publish, so a merge is a release, not just an
integration:

- **`dev`** publishes a `v<series>.N-dev` build (via GitHub Actions) to
  `https://apps.saskvalleytech.com/plg/dev/latest.json`, offered by the in-app updater to
  anyone on the Dev channel, and a Gitea prerelease.
- **`main`** runs `release.yml` (mirrored to GitHub, which builds) and publishes a **production** release for
  everyone on the Production channel. Confirm before merging to `main`.
  `release.yml` runs `assembleRelease` and desktop packaging only (no tests, no lint),
  so a `main` release is only as verified as the `dev` build it replays.

## iOS

All shared code lives in `shared/src/commonMain` and must stay free of JVM
APIs: `java.*`, `System.*`, `synchronized`, `String.format`, `Math.*` and the
like do not exist on iOS. Use the shims in `org.prolibertate.games.platform`
(`currentTimeMillis`, `IoDispatcher`, `PlatformLock`/`withLock`, `AtomicFlag`,
`CopyOnWriteList`, `SystemFileSystem`, `systemLanguageTag`) and
`i18n.formatText` instead. `jvmCommonMain` holds only the JVM actuals and
`StreamConnection`; `iosMain` holds the iOS actuals, `IosLanTransport`
(Bonjour + POSIX sockets, wire-compatible with the Android and desktop
transports), `IosSoundPlayer`, `IosUpdater` and `MainViewController`. Strings
are compiled from the `values*/strings*.xml` files into Kotlin tables by the
`generatePlgStrings` task; nothing parses XML at run time.

Linux cannot compile the iOS targets (the Gradle plugin disables them), so
`./gradlew :shared:compileCommonMainKotlinMetadata` is the local check that
common code has not reached for a JVM API. The app shell is `iosApp/`, an
XcodeGen spec (`iosApp/project.yml`) rather than a committed `.xcodeproj`;
see `iosApp/README.md`.

iOS builds on GitHub in parallel with everything else: the `build-ios` job
(macOS runner) in `.github/workflows/ci.yml` and `release.yml` uses the same run
number + `plgVersionRunOffset`, so it carries the same version tag. Android and
desktop deploy to Cloudflare Pages/R2 (`deploy-pages`) and sync to Gitea
(`sync-gitea`) as soon as `build` finishes without waiting on macOS; when
`build-ios` finishes, it refreshes the rolling GitHub release `ios-dev` or
`ios-prod` (an unsigned `.ipa` and `ios-latest.json`, which `site/index.html`
reads from the GitHub API next to each channel's `latest.json`) and
`sync-gitea-ios` attaches the versioned `.ipa` to the same Gitea release
(serialised with `sync-gitea` via a shared concurrency group).
`ios.yml` is now a manual (`workflow_dispatch`) artifact-only build. The helpers are
`.github/scripts/ios-vars.sh`, `package-ios.sh` and `publish-ios-release.sh`.

The Gitea-to-GitHub mirror is the `mirror-github` job in `ci.yml` (dev) and
`release.yml` (main), pushing only the branch it just received with the
`GH_MIRROR_TOKEN` secret (unset: the job skips). It is deliberately not Gitea's
built-in push mirror: that runs `git push --mirror`, which deletes every GitHub ref
Gitea lacks, including the `ios-dev` and `ios-prod` release tags the download page
reads. Each workflow checks `github.server_url`, so on GitHub only the build jobs run
and on Gitea only `mirror-github` does.

## Katan

The island game is catalogue id `catan`, shown as **Katan**. It has two expansions
(toggles, `CatanOptions.expansions`; none on is the base game): the base game (`docs/RULES-catan.md`), Cities & Knights
(`docs/RULES-catan-ck.md`, code in `game/catan/CatanCk*.kt`, state behind
`CatanState.ck`, which is null in the base game) and Seafarers
(`docs/RULES-catan-seafarers.md`, code in `game/catan/CatanSea*.kt`, state behind
`CatanState.sea`); the two can be switched on together. The base and Seafarers rules read the board from `state.topo`, not from
`CatanBoard` directly, because a Seafarers map is not the 19-hex island
(Cities & Knights also reads `state.topo`, so it runs on a Seafarers map too). The
Catan Universe reverse engineering that shaped the landscape HUD and trade board
is in `docs/RE-catan-universe.md`. The screen is layered; see
`docs/UI-catan.md` before changing it.

## Bash output is filtered before it reaches the model

`.claude/settings.json` registers a `PreToolUse` hook on `Bash` that rewrites
each command through [rtk](https://github.com/rtk-ai/rtk): `git status` runs as
`rtk git status`, and rtk compresses the output. Write commands normally — the
rewrite is transparent and costs nothing to invoke.

Measured on this repo rather than quoted from rtk's README:

| Command | Raw | Filtered | Saved |
| --- | --- | --- | --- |
| `git diff HEAD~3` | 521 KB | 28 KB | 95% |
| `grep -rn "fun " app/src/main` | 117 KB | 19 KB | 84% |
| `find . -name "*.kt"` | 7.7 KB | 1.7 KB | 79% |
| `git log -20` | 20 KB | 5.3 KB | 74% |
| `git diff --stat` | 4.0 KB | 4.0 KB | 1% |
| `ls` of a single package | 50 B | 62 B | −24% |

The saving is all in the large outputs, which is the point — a full diff of a
few commits is otherwise most of a context window. Already-compact output grows
slightly, because rtk adds a header; at those sizes it does not matter. `rtk
gain` reports what the current session has actually saved.

Two limits are worth knowing. The `Read`, `Grep` and `Glob` tools are not
`Bash`, so they never reach the hook and are unaffected; a deliberate `rg` or
`find` in a shell *is* filtered. And filtering never truncates a file: `cat`
becomes `rtk read`, which was checked byte-for-byte against this repo's longest
Kotlin source (`GameSetupScreen.kt`, 946 lines) and came back identical. Commit
messages survive the rewrite intact, quotes and colons included. To bypass
filtering for one command, run `rtk proxy <cmd>`.

## rtk is reinstalled at the start of every session

The container starts empty, so `.claude/hooks/session-start.sh` installs rtk
before the session does anything. It pins `RTK_VERSION`, because the installer
otherwise asks `api.github.com` for the latest tag and the proxy answers 403 for
every repository except this one — the lookup fails and takes the install with
it. Bump that variable by hand.

The hook is written not to matter when it fails. Outside the sandbox it installs
nothing and just prints the command to run, since dropping a binary into
someone's `~/.local/bin` uninvited is not its business; if the download fails it
says so and exits clean. With rtk absent the rewrite hook no-ops, and the only
consequence is verbose output.

# MusicBee Remote

These instructions apply throughout the repository. MusicBee Remote is a Kotlin Android app that controls MusicBee through a JSON protocol over TCP.

## Where to work

- `app/` wires navigation, Koin dependencies, background services and the two product flavors.
- `core/networking/` owns the socket client and Moshi protocol models. `core/data/` owns Room, migrations and paging. `core/queue/` handles queue operations.
- `core/ui/` contains shared Material 3 components and theming. `core/common/` and `core/platform/` provide shared utilities and Android integrations.
- `feature/` groups screens and behavior by domain, including playback, library, settings, widgets and mini controls.
- `baselineprofile/` generates Android baseline profiles.

See [ARCHITECTURE.md](ARCHITECTURE.md) for module boundaries and [CONTRIBUTING.md](CONTRIBUTING.md) for the contribution workflow.

## Code and documentation

- Use names, types and small functions to make behavior clear.
- Enforce limits and invariants in code. Give thresholds and units meaningful names, centralize repeated checks in a function, and use types to rule out invalid states where practical.
- Test boundary conditions and invalid inputs. For a numeric limit, cover values below, at and above the threshold. For a bug fix, add a regression test that reproduces the failure.
- Keep KDoc and comments brief. Document contracts, invariants, units, side effects or workarounds only when readers cannot infer them from the code. Omit comments that restate the implementation, narrate steps or add no information.
- Keep existing explanations accurate when changing behavior. Put longer design rationale in [ARCHITECTURE.md](ARCHITECTURE.md).
- Follow the existing MVVM and repository patterns. Keep business logic out of composables. Expose UI state through `StateFlow` and collect it with `collectAsStateWithLifecycle()`. Use `UiMessageQueue` for one-time messages.
- Inject `AppCoroutineDispatchers` instead of hardcoding dispatchers. Use `runTest` for coroutine tests and Turbine for flow assertions.

## Build and verification

Run the Gradle wrapper from the repository root. Use the JDK version in [.java-version](.java-version) to match CI. Check `mbrc.sdk.compile` in [gradle.properties](gradle.properties) for the Android SDK platform.

Use `githubDebug` for local development. The Play flavor includes Firebase and Crashlytics. Local app builds check for `app/google-services.json`. If it is missing, [the CI fixture](config/dummy-google-services.json) covers the GitHub debug and release package names. Preserve any existing local configuration.

Start with the affected module. Choose broader checks based on what changed.

| Goal | Command |
| --- | --- |
| Build or install locally | `./gradlew :app:assembleGithubDebug` or `./gradlew :app:installGithubDebug` |
| Run a focused test | `./gradlew :feature:playback:testDebugUnitTest --tests "*ViewModelTest"` |
| Run all module unit tests | `./gradlew testAll` |
| Check formatting, detekt and Android lint | `./gradlew staticAnalysisAll` |
| Format Kotlin in one module | `./gradlew :app:formatKotlin` |
| Check Compose screenshots | `./gradlew :app:testGithubDebugScreenshotTestDefaultTestSuite` |
| Run static analysis, tests and screenshots | `./gradlew verifyLocalAll` |
| Generate debug unit test coverage | `./gradlew koverHtmlReportUnit` |

Screenshot tests live in `app/src/screenshotTest/kotlin/`. For intentional UI changes, review the differences before updating references with `./gradlew :app:updateGithubDebugScreenshotTestDefaultTestSuite`.

For R8 or resource shrinking changes, exercise a minified release build. Verify widget callbacks, which Glance constructs through reflection.

On Linux hosts with the protected offline verifier, see [local Android checks](docs/local-android-checks.md).
Use `scripts/mbrc-check verify quick` for offline module tests and assembly. See the [verification skill](.agents/skills/mbrc-check/SKILL.md) for command selection. With explicit permission for a disposable
emulator, `scripts/mbrc-check verify smoke` builds and verifies the Library journey in isolation.
Never grant standing execution permission to a checkout-controlled script.

## Translations and releases

Before tagging a release, [refresh and review baseline and startup profiles](docs/local-android-checks.md#performance-checks-before-a-release), then benchmark the resulting build. Keep USB device operations separate from offline verification.

- Follow [TRANSLATING.md](TRANSLATING.md) for localized strings and plurals. Preserve format arguments and check repeated labels across modules.
- Keep [CHANGELOG.md](CHANGELOG.md) and [What’s New](app/src/main/res/raw/changelog.xml) in sync. Identify machine-translated languages that still need native review and invite corrections.
- Use Conventional Commits, for example `feat(#123): add dark mode toggle`.

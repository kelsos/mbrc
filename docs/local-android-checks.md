# Local Android checks

Run from the root of a registered checkout on a Linux host with the project's protected offline verifier. The CLI uses Python 3.11+ standard library modules. The CLI has no pip dependencies.

| Command | What it does |
| --- | --- |
| `scripts/mbrc-check doctor` | Check required local files and KVM access. Does not boot a guest or contact ADB. |
| `scripts/mbrc-check build` | Assemble githubDebug offline and sign a staged copy with the local project debug key. |
| `scripts/mbrc-check test all` | Run the project's testAll task. |
| `scripts/mbrc-check test fast-scroll` | Run FastScrollbarTest on branches where the suite exists. |
| `scripts/mbrc-check verify quick --dry-run` | Preview tasks and guest usage without building, writing reports or touching ADB. |
| `scripts/mbrc-check verify quick` | Test directly changed modules and build githubDebug. No emulator. |
| `scripts/mbrc-check cleanup` | Remove abandoned APK staging directories for this checkout under the run lock. Keeps reports, caches and devices. |
| `scripts/mbrc-check cleanup cache` | Delete this checkout's private Gradle cache under the run lock. The next build is cold. |
| `scripts/mbrc-check verify smoke` | Build and verify navigation in a fresh emulator. |
| `scripts/mbrc-check verify full` | Run verifyLocalAll and assemble, then run the same isolated smoke check. |
| `scripts/mbrc-check report latest` | Print this checkout's most recent JSON result without running checks. |
| `python3 -I scripts/verification/test_check.py` | Exercise the CLI and guest guardrails with local fixtures and mocks. |

Quick mode compares the branch to local `main` and includes uncommitted and untracked paths. Changes outside the modules select all unit tests, except docs, scripts, agent and CI files when a module also changed. No module matches also selects all unit tests. Use full verification for downstream consumers of a changed module.

## Optional local installation

From the main checkout, review the launcher, installer, guest and verifier sources. The checkout needs a real `.git` directory. Run this only when local installation is authorized.

```sh
python3 -I scripts/verification/install.py
```

This copies the launcher and guest to `.codex/` without changing approval rules. It refuses to overwrite installed files. It preserves any existing executable `.codex/verify`. On a fresh installation it adds the supplied offline verifier with a separate writable Gradle home per checkout. This requires locally cached wrapper distributions, dependencies and Robolectric artifacts. The cache can reach several gigabytes. Run `cleanup cache` before removing a worktree, with no direct verifier run in progress. A fresh backend expects the Linux JDK directory layout used by this project.

Invoke the installed launcher by its absolute path from a registered checkout root. An installation is a snapshot. Review and update it manually when the source changes. The host must protect the installation directory against agent writes. Read-only file modes alone cannot enforce that boundary. Existing permission rules still apply. The installer does not authorize unattended operation.

## Validate a fresh install without modifying your checkout

Run `python3 -I scripts/verification/host_check.py` from a reviewed checkout on the Linux host.
The check creates a throwaway Git repository with two linked worktrees under the user's cache
directory. It exercises the real installer and Bubblewrap backend. A small probe takes the
place of Gradle and checks the sandbox from inside. It verifies separate writable caches, warm
reuse, hidden agent folders, read-only dependency mounts and loopback networking. It also checks
that unregistered directories and installation tasks are rejected. Only the test's own directories
are removed. The check needs local SDK and Gradle inputs, but does not boot a guest.

For a real cold build, use a separate clean local clone with the reviewed CLI changes committed
and no existing verifier. On a host where the new backend is authorized, install it there, run
`.codex/mbrc-check build` twice, then `.codex/mbrc-check test all`. Compare the first and warm
reports. With explicit emulator approval, run `.codex/mbrc-check verify full` and check its
unit, screenshot and guest results. Keep the existing checkout and its verifier intact.
A build using a pre-existing verifier validates that backend only.

## Permissions and isolation

Review the checkout scripts before running them outside a restricted environment. Obtain explicit permission for the emulator run. A single smoke run covers boot, debug install, app launch, UI inspection, taps and teardown. No additional device commands are needed. Never add these editable scripts or the interpreter to a standing allowlist.

The current entry point expects the main checkout's existing `.codex/verify` and its registered checkout layout. That local helper runs Gradle offline. On a clean checkout the CLI creates the ignored app configuration from the dummy fixture once and preserves existing files. It stages the APK separately before starting the guest. An existing verifier may still share a writable Gradle cache across checkouts. Avoid parallel builds with that backend.

The guest needs Linux Bubblewrap, KVM, a local Android SDK under the user's home, stable build-tools with aapt2, the emulator, platform-tools and an API 35 Google APIs x86_64 image. Doctor reads the JDK and compile SDK from the checkout and selects the highest installed stable build-tools version with aapt2. No SDK installation or dependency downloads are attempted.

Each smoke run uses a private network namespace, private ADB server, fresh emulator storage and temporary home. The only host device explicitly bound is KVM. The guest sees read-only system tools, selected SDK directories, the runner and a staged APK. It has no host repository mount, host ADB socket, USB transport, personal AVD or LAN route. Namespace teardown discards emulator state. No screenshots, UI XML or app logs are exported.

The smoke check verifies a debuggable APK with the expected package, launch, navigation and all four Library tab labels. It does not prove a plugin connection, loaded content, artwork or playback. See the [implementation plan](verification-cli-plan.md) for future journeys and the protected launcher.

## Debug signing

The CLI signs a separate copy of the GitHub debug APK after checking the package ID and
debuggable flag. The Gradle output, Android Studio key and release signing settings stay
unchanged. Use the CLI copy for updates across worktrees. After a successful build, quick,
smoke or full run, find it at `~/.cache/mbrc-check/<checkout>/debug.apk` using the
`checkout` field in the JSON report. Check `apk_sha256` before using a cached file.
A failed run can leave the preceding successful artifact in place.

The main checkout's canonical path identifies one local debug key shared with its registered
worktrees. Other clones, users and moved checkouts get different identities. The CLI creates
the key once under `~/.local/share/mbrc-check/` and keeps it separate from build caches.
Protect this directory. Do not commit or upload it. Removing it breaks compatibility with
existing installations. The report's `debug_cert_sha256` is the public certificate fingerprint.

Gradle and the emulator cannot access the signing directory through the CLI mounts. Only the
isolated signing step mounts the project identity, read-only. Sign only reviewed changes.
Any build signed with the same key can update the debug app and access its data. A phone
with a different debug certificate still requires the original signing identity for an
in-place update. Never uninstall an existing app automatically.

## Results and recovery

The latest report is a snapshot. Check the command, revision and dirty flag before reusing it. Valid Gradle cache hits count when the requested task ran or was current and its XML has passing cases. A skipped task or an entirely skipped module fails verification. Full runs also parse the GitHub debug screenshot suite report.

JSON is the default and `--json` is accepted explicitly. The JSON result includes the checkout ID, revision, dirty flag, duration, outcome and relevant task, APK or action details. The latest result lives in the checkout-specific directory under `~/.cache/mbrc-check/`. Exit codes are 0 for success, 2 for usage or lock conflicts, 3 for environment/input failures, 4 for build or test failures, 5 for guest failures and 6 for timeouts or interruptions. Reading a report only prints its saved result, so check the `ok` field.

- For missing prerequisites, check the false entries in `doctor`. Obtain approval before installing anything.
- For an offline build failure, use the protected verifier directly with the corresponding task to inspect its diagnostics. Never retry by silently enabling network access.
- For a checkout lock conflict, let the other run finish. This lock does not coordinate manual Gradle runs.
- For a boot, focus or selector failure, examine the guest checks. Never fall back to another device. A retry boots a fresh guest.

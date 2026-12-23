# Local Android verification CLI

Implementation in progress. See [local Android checks](local-android-checks.md) for the working commands.
This document also describes future capabilities.

## Goal

An agent in any registered checkout runs one command to build and verify the GitHub debug app against synthetic data. A plugged-in phone, a running Android Studio emulator, a real MusicBee plugin and GitHub remain outside its reach. A missing prerequisite produces a precise failure. Nothing downloads or changes host settings automatically.

The first useful result is a clean boot, a verified launch, a drawer navigation check and a report. A second milestone reproduces the fast-scroll investigation without private media, fixed coordinates or throwaway scripts.

## Proposed interface

Run from the checkout root. The installed launcher resolves the physical checkout and its registered Git worktree. No caller-supplied paths, serials, hostnames, command strings or passthrough flags.

| Example | Contract |
| --- | --- |
| `mbrc-check doctor` | Read-only checks for launcher version, checkout, SDK, image, JVM, virtualization and offline inputs. Report missing items without probing phones. |
| `mbrc-check build` | Assemble only githubDebug and identify the APK by digest. |
| `mbrc-check test fast-scroll` | Run the registered focused tests. Fail if no tests matched. |
| `mbrc-check verify smoke` | Build, boot fresh, install, launch, navigate, assert, report and tear down. |
| `mbrc-check verify library` | Add a synthetic plugin, initial sync and library journeys. |
| `mbrc-check bench fast-scroll` | Measure validated jumps separately from cached releases and tab changes. |
| `mbrc-check verify full` | Run verifyLocalAll, assembly and the emulator journeys serially. |
| `mbrc-check report latest` | Read the last sanitized report for this checkout, including failed steps. |

A machine-readable output option emits one versioned JSON result. Keep the public interface small. Prefer a new named journey with assertions to unrestricted click, shell, log or file APIs. Do not add a ship command.

## Trust boundary and approvals

- Keep the trusted launcher and its policy outside editable checkouts. Install a reviewed, versioned copy in a protected local location. Only that absolute executable is a candidate for prefix approval. A checkout script, Python interpreter, Gradle wrapper or adb binary must never receive blanket host approval.
- Version the CLI source, schemas, tests, scenario descriptions and optional on-demand skill in the repository. Treat branch content as untrusted. Run branch code only in the build sandbox or isolated guest. Do not import checkout modules, source shell files or evaluate repo configuration in the trusted launcher. Use closed argument lists, a clean environment and fixed tool paths.
- Current device rules still require explicit approval for emulator operations. Before unattended operation, obtain a narrow policy change permitting only named scenarios on launcher-created disposable guests. Until then, require approval for the complete emulator run. A CLI cannot grant itself that permission.
- Keep physical devices, existing AVDs, private data, real plugin/LAN access, network downloads, SDK changes, personal and release signing keys, publishing, pushes, PRs and uploads outside the CLI. Keep the existing read-only Android helper for separately authorized host queries.
- Acceptance test the boundary before approving the launcher. Pass a hostile checkout, symlink, extra argument, forged lease, malformed report and wrong package. Each must fail without reaching a host device, credential, service or arbitrary output path.

## Implementation slices

### 1. Offline build and report

- [x] Start with a small standard-library Python CLI and mocked subprocess tests. Map typed commands to the existing protected offline verifier. Preserve the current task allowlist, environment isolation and offline mode. Do not copy its host-specific paths into tracked files.
- [x] Resolve the main checkout and registered linked worktrees under the two existing worktree roots. Verify using trusted Git with sanitized configuration. Derive a stable checkout ID from the canonical path, not the branch or HEAD. Keep a separate run ID and record HEAD, dirty state and APK digest.
- [ ] Check the project's Java version and SDK properties. Support a clean checkout with the repository's dummy Google Services fixture in a disposable build area. Preserve existing configuration. Never copy real configuration from another worktree. Test cold checkout behavior.
- [x] Serialize builds per checkout. A shared writable Gradle home can leak state between branches. Give each checkout its own writable cache and debug identity, backed by read-only dependency caches. Use one consistent build environment. File a separate verifier change if isolation cannot be guaranteed with the current wrapper.
- [ ] On incremental KSP failure, retain a short diagnosis and allow one bounded retry with fresh run-owned generated outputs. Never delete user caches or silently switch to unrestricted Gradle. Report unavailable dependencies and stop for approval.
- [x] Validate an immutable staged copy of the expected APK, including package, debug flag and digest. Require com.kelsos.mbrc.dev. Sign only the staged GitHub debug output with the project debug key. Reject arbitrary input, uninstall and variant fallback.

Done when a clean worktree builds offline, missing inputs are actionable, invalid commands fail before execution and a second invocation can reproduce the result.

### 2. Disposable emulator smoke test

- [x] Prototype Linux isolation first. Use a private network namespace with loopback only, private HOME, temporary AVD data, isolated adb server and keys, read-only SDK and only required virtualization devices. No host USB, adb sockets, display, home, LAN routes or credentials. Keep emulator and build in separate sandboxes. Confirm KVM and emulator boot work under these restrictions. Fail closed if unavailable.
- [ ] Start from the installed API 35 Google APIs x86_64 image where available. Compile against the project's configured SDK independently. Pin image revision, locale, font scale, viewport, density, navigation and animation settings in the report. Never reuse a personal AVD or persist guest snapshots.
- [ ] Own a process group and lease per run. Wait with deadlines for boot, package manager and a responsive UI. Bind to exactly one guest in the private server and verify its emulator identity and boot ID. Recheck before each operation. Reject ambiguity, disconnect or replacement. Never use default adb targeting or kill the host server.
- [x] Install the staged APK, dismiss expected onboarding, open the drawer and assert Library. Adapt navigation concepts from baselineprofile/Journeys.kt. Its benchmark target uses the shipping ID and must not be installed. Keep scripts/capture-screenshots.sh outside this path.
- [ ] Tear down on success, failure and cancellation. Reap only resources proven to belong to a dead lease. Keep bounded sanitized output under a private per-checkout report directory outside Git.

Done when two worktrees can run simultaneously without shared writable state and a simulated attached phone or unrelated emulator receives zero operations. Test boot timeout, install mismatch, foreground loss, cancellation and orphan cleanup.

### 3. Deterministic library journeys

- [ ] Run a small fixture server beside the emulator inside the same isolated namespace. Connect through a guest-only route such as a fixed adb reverse mapping. Prove the app accepts that endpoint first. Never bridge the host LAN. Exercise the real JSON socket framing, handshake and paging using synthetic records. The existing mocked API tests do not provide a standalone server.
- [ ] Seed empty, short and 15,000-track libraries with stable IDs, accented and non-Latin titles, duplicate names, deterministic covers and known missing covers. Include controlled delay, disconnect and retry. Reject unexpected fixture commands. Never import an actual music library.
- [ ] Use Compose instrumentation or UI Automator selectors and measured bounds. Prefer existing tags and accessibility labels. Expose test identifiers only where necessary. Wait for asserted state with deadlines. Abort unexpected foreground transitions. Verify launch, sync, tabs, menu taps, top and bottom IDs, grid mode, reversal, cached release, retry and artwork recovery.
- [ ] Cover the thumb-visibility threshold below, at and above three screens. Assert no intermediate page requests when dragging. Count missed gestures as failures, not unusually fast samples. Report fixture coverage separately from real-plugin compatibility.

### 4. Performance and agent integration

- [ ] Record time from release to readable rows and complete covers, worst frame per gesture, frame count, jank, refresh duration and sampled PSS. Exclude warm-up from summaries and report invalid runs separately. Alternate direction and comparison order. Compare like builds and guests. Emulator debug numbers are diagnostic and cannot establish physical-device release performance.
- [ ] Store only bounded, package-filtered diagnostics and cropped synthetic failure evidence. Redact messages by default. Keep raw screenshots, logs and UI dumps out of Git and remote reports. No automatic uploads.
- [x] Publish a short command map in AGENTS.md only after commands work. Put scenario recipes, evidence interpretation and recovery in an optional verification skill. Keep safety checks executable regardless of which agent invokes the CLI.

## Result contract

Emit schema version, run ID, checkout ID, revision and dirty flag, scenario, fixture version, APK hash, image revision, step durations, assertion counts, failure code, safe next action and cleanup status. Return success only when all required assertions ran and cleanup succeeded. Distinguish invalid requests, missing offline inputs, isolation failures, build errors, app failures and inconclusive measurements. Include a regression test for every failure class.

## Current rollout

The checkout CLI has completed real offline builds and fresh API 35 navigation checks. CI runs
its standard-library tests and ShellCheck without a device. The optional installer preserves an
existing verifier. The fresh-install backend has passed cold and warm builds, all unit tests,
static analysis and screenshots with real offline caches on one host. Repeat this on each new host. Existing shared writable caches and the remaining multi-worktree isolation
tests need separate review before granting unattended access.

## First review gate

Review the threat model and command grammar with a fake runner before enabling any new host permissions. Then demonstrate one offline smoke run with explicit approval. Promote only that verified path to standing permission. Add the library and benchmark scenarios independently after their isolation and negative tests pass.

## Design references

- [pstack verification guide](https://github.com/cursor/plugins/blob/main/pstack/docs/guide/06-verify-and-ship.md) for a reusable app-control interface and evidence from real journeys.
- [OpenAI harness engineering](https://openai.com/index/harness-engineering/) for worktree isolation and executable constraints.
- [Anthropic Agent Skills](https://www.anthropic.com/research/equipping-agents-for-the-real-world-with-agent-skills) for on-demand guidance and deterministic scripts.

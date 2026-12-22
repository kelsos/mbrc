---
name: mbrc-check
description: Verify local MusicBee Remote changes with offline Gradle checks or a disposable Android emulator. Use for build checks, Library smoke tests and interpreting verification reports.
---

Run from the target checkout root. Prefer the reviewed launcher in the main checkout's
`.codex/mbrc-check` when installed. Never install tools or change permission rules implicitly.
See [local checks](../../../docs/local-android-checks.md) for setup and failure recovery.

- Use `verify quick --dry-run` to see which modules the checkout selects. Run `verify quick` for offline tests and debug assembly.
- Use `test fast-scroll` only on branches with that suite.
- For UI verification, obtain any required emulator approval, then use `verify smoke` or `verify full`. Never fall back to a phone, host ADB or an existing AVD.
- Report the command, revision, dirty flag, pass and skip counts when present, and failed phase. Check the command and revision before relying on `report latest`. A successful Library smoke run verifies navigation only.
- If the required launcher is absent, use the project's approved offline verifier for build checks. Do not fetch missing dependencies without approval.

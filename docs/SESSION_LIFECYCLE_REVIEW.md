# FocusGate Session Lifecycle Review

**Branch:** `fix/session-clock-stop-race`  
**Reviewed baseline:** `edd58fb33fc626991b4f7645c68ecc969d0dea43`  
**Review type:** Static source review and automated CI verification; physical-device validation is outstanding  
**Date:** 2026-12-21

## Scope reviewed

- `FocusSessionService`: normal stop, strict-mode stop protection, runtime pause, sticky restart, expiration, and Pomodoro phase transitions.
- `ScheduledStartActivity`: scheduled-start refusal guards consult `SessionClock.isActive` rather than treating a positive wall-clock mirror as proof of a live session. `MainActivity` deliberately retains some persisted wall-clock deadline checks to reconcile expired Pomodoro phases before the foreground service updates phase metadata; replacing those checks indiscriminately can unlock controls too early.
- `SessionClock`: monotonic deadline ownership and clearing (reviewed alongside the current PR changes).
- `FocusRuntimeManager`: global pause, session cleanup, VPN shutdown, and schedule refresh.
- `FocusScheduleReceiver` and `FocusScheduleBootReceiver`: scheduled starts, reboot cleanup, and rescheduling.
- `FocusBlockAccessibilityService`: connection heartbeat, reconnect initialization, commitment usage checkpointing, screen-off handling, and disconnect cleanup.
- `VpnDnsBlockService` and `FocusProfileVpnController`: VPN consent revocation, tunnel worker exit, heartbeat invalidation, and stop paths.
- `FocusStatsManager` and `CommitmentUsageStore`: idempotent finish behavior and persisted usage lifecycle.
- `AndroidManifest.xml`: service and receiver declarations.

## Static-review conclusions

1. Normal session stop closes statistics before clearing the session clock. The statistics manager removes its start marker, so repeated cleanup calls do not count the same session twice.
2. Global runtime pause disables callbacks first, closes an active session, clears session metadata and both clock deadlines, marks VPN readiness false, stops foreground services, and refreshes scheduled alarms.
3. A sticky session-service restart with no wall-clock deadline cleans up instead of reviving a session. An expired live deadline proceeds through the normal completion path.
4. Pomodoro transitions create a new phase deadline through `SessionClock.start`; the overall session statistics remain associated with the original session start marker.
5. Accessibility reconnection checkpoints any in-memory usage delta, resets the in-memory tracker, and starts a fresh readiness heartbeat. Disconnect/interruption paths stop the ticker and checkpoint accumulated foreground time.
6. VPN readiness is not inferred from saved consent alone. Revocation, worker termination, tunnel closure, and service destruction invalidate readiness.
7. Scheduled starts require current readiness for the services the profile needs. A missing prerequisite results in a user-facing reminder rather than silently claiming that blocking is active.
8. Boot handling closes persisted session statistics as interrupted, clears the clock, stops the VPN, and rebuilds future schedules.

9. A repository-wide scan of the app's Kotlin source found no remaining session-deadline mutation outside `SessionClock`; remaining `session_end_at` references are deadline reads, persisted-marker cleanup checks, or the clock's own key. Both scheduled-start guards use `SessionClock.isActive`. MainActivity's Pomodoro phase reconciliation continues to rely on its persisted deadline marker where appropriate.
10. Removed unused `session_end_at` reads from the Accessibility service and unused deadline-key constants from the Commitment and Accessibility activities/services; these values were not participating in behavior.
11. Inconsistent monotonic clock state is distinguished from a genuinely expired deadline. Invalid/rebooted clock state closes the session as interrupted and does not mark a Pomodoro phase as completed.
12. The service-start failure and Pomodoro boundary retry-exhaustion paths now close statistics before clearing session markers, and the completion path is covered by an idempotency regression test.

## Platform constraints and remaining risks

- Android force-stop is an OS-level stop. FocusGate cannot promise to restart its services or enforce blocking until the user launches it again. This is a platform constraint, not something a receiver can reliably bypass.
- Reboot, force-stop, OEM background restrictions, service revocation, and VPN failure still require device-level validation. Static review cannot prove vendor-specific lifecycle behavior.
- Follow-up hardening on `cf76da297924bb3a611535cc2f6709033b2258d1` updates boot cleanup to detect interrupted sessions from the session-start marker or active-mode marker even when the wall-clock deadline is already absent. It closes any remaining stats marker, clears session metadata, and resets Commitment usage only when the interrupted active mode was strict.
- Follow-up hardening on `6609bcc4941330fec78983fc8515d3dab8c9a41e` applies the same persisted-session detection to global runtime pause, preventing an orphaned statistics start marker from being removed without first recording the interrupted session.
- Follow-up hardening on `9d432221330df9c3fd317d1252f6b8a4ff733e9f` applies persisted-session detection to scheduled profile starts. This also resets stale Commitment usage when replacing an interrupted strict session even if its wall-clock deadline was already cleared.
- The next strict session also resets the usage store before starting. SessionClock's unit/instrumented tests cover reboot and unknown-boot clock states, but the boot receiver's full cleanup path has not been validated by an actual device reboot.
- The VPN heartbeat confirms that the TUN worker is alive, not that every DNS packet path or encrypted-DNS bypass is blocked. The implementation itself documents that the known resolver endpoint list is not exhaustive.
- Accessibility readiness is process-local and intentionally fails closed after process death. The UI must continue to communicate unavailable blocking rather than implying protection is active.

## Validation status — latest application code

**Validated application commit:** `cf8a122a4a051c4744f3f1501cc4b770067b8f32`  
**Date:** 2026-12-21

- **JVM unit tests:** `testDebugUnitTest` passed in both Android emulator matrix jobs.
- **Android instrumentation:** 44/44 tests passed on API 29 and 44/44 passed on API 35. Both jobs reported 0 failures and 0 skipped tests.
- **Build and lint:** Debug APK build, Debug/Release lint, Release R8 Kotlin metadata verification, and guards rejecting unsigned Release APK/AAB packaging all passed. The Release rejection is intentional when the private signing key is absent; no signed Release artifact was produced.
- **CodeQL:** Java/Kotlin and GitHub Actions analyses completed successfully.
- **OSV-Scanner:** dependency resolution/lockfile generation and the scanner completed successfully. The pull-request check reported no new alerts in code changed by this PR; this is not a guarantee against unknown or unscanned vulnerabilities.
- **CI run references:** Build [50787245552](https://github.com/khalilziad378-alt/FocusGate/actions/runs/50787245552); emulator tests [50787245575](https://github.com/khalilziad378-alt/FocusGate/actions/runs/50787245575); CodeQL [50787245614](https://github.com/khalilziad378-alt/FocusGate/actions/runs/50787245614); OSV [50787246065](https://github.com/khalilziad378-alt/FocusGate/actions/runs/50787246065).
- **Device validation:** still outstanding. No test has yet been performed on the Infinix Smart 5 / Android 10 / XOS device. Emulator CI is not a substitute for OEM lifecycle testing.

### Additional SessionClock and statistics hardening on this application commit

- `SessionClock.start`, `remainingMillis`, `isActive`, `isExpired`, and `clear` are synchronized within the application process. `clear` writes the wall-clock deadline as zero and removes the monotonic deadline and saved boot marker together.
- A known saved boot count combined with a missing monotonic deadline, a changed boot count, or an unreadable current boot count fails closed. Such a state is treated as an interrupted session, not successful timer expiry or a Pomodoro phase transition.
- The service and activity cleanup paths finish statistics before deleting the persisted session-start marker. Service-start failures and exhausted Pomodoro-boundary retries clear the persisted session state instead of leaving a timerless session.
- Instrumentation tests verify that clearing cannot resurrect the deadline, a new session can start after clear, and both interrupted and completed sessions are counted only once.

### Global stop persistence hardening — 2026-12-22

- The explicit global stop now stages the global-disabled flag, clock tombstone, monotonic-deadline removal, active-session marker cleanup, notification-filter reset, Pomodoro reset, Commitment usage reset, and interrupted-session statistics in one SharedPreferences.Editor transaction.
- The transaction is serialized with SessionClock.start/read/clear and uses commit() only for the explicit global-stop path. Routine timer/service cleanup retains asynchronous writes.
- The UI executes the durable stop on a worker thread and reports when Android does not confirm the disk write; it no longer performs the synchronous commit on the main thread.
- Instrumentation coverage now creates a persisted Commitment session, globally stops runtime, checks all session markers and statistics, re-enables runtime, and verifies the old deadline cannot return.
- This change has been committed on the review branch; build and emulator CI status is not yet available for this commit.
## Additional hardening completed on this review branch

1. Commitment usage is checkpointed using elapsed time. A lost Accessibility connection is latched for the active Commitment session; a reconnect does not silently restore a session after an unobserved interval. The normal `onInterrupt()` callback is not treated as a disconnect.
2. The Commitment foreground service fails closed after a bounded Accessibility outage, while an already expired timer is still completed normally rather than being reclassified as an interruption.
3. Website-blocker readiness is based on a live VPN worker heartbeat, not a persisted active Boolean. Removing the final blocked domain stops a possibly stale service and clears the readiness marker.
4. The DNS test requires evidence of a local blocked-counter increment in addition to an NXDOMAIN response, avoiding false success when the upstream resolver independently returns NXDOMAIN.
5. Scheduled profile occurrences are not silently discarded when another session is active or notification delivery is unavailable. Missed reminders are persisted, synchronized, and consumed once. The session and reminder notification channels are checked independently.
6. NotificationListener readiness now distinguishes permission granted from a live connection with a fresh heartbeat. Disconnect requests a system rebind, the session notification warns when the optional filter is unavailable, and scheduled starts wait briefly for an actual connection or offer a continuation without this optional feature.
7. Android Q / low-RAM NotificationListener restrictions are detected using the system's `ActivityManager.isLowRamDevice()` classification. The app does not infer this device flag from RAM capacity alone.

## Remaining device-level validation

- On the Infinix Smart 5, record the result of `ActivityManager.isLowRamDevice()` and verify whether Android 10 permits NotificationListener binding on this OEM build.
- Test Accessibility and NotificationListener disconnection/reconnection, including system settings revocation and app process recreation.
- Test VPN TUN establishment, blocked and allowed DNS requests, DNS test counter evidence, network switching, VPN revocation, and known encrypted-DNS bypass limitations.
- Test reboot, force-stop, battery/background restrictions, and scheduled alarm delivery under XOS.
- Confirm the user-facing warning text accurately reflects each unavailable service.

## Merge recommendation

Do not merge based only on emulator and CI results. The current branch remains a review candidate until the physical-device lifecycle and VPN checks above are completed. No PR merge or Release package was produced by this review.

## Statistics duration clock hardening — 2026-12-23

A functional issue was identified during the follow-up review: session enforcement used `elapsedRealtime`, but `FocusStatsManager` previously derived recorded duration by subtracting wall-clock timestamps. A manual device-clock change during a session could therefore distort the statistics even while the actual countdown remained correct.

The isolated correction on branch `fix/monotonic-session-statistics` changes the statistics duration calculation as follows:

1. At session start, persist the wall-clock start (for calendar-day attribution), monotonic `elapsedRealtime`, the Android boot count, and the planned **total** session duration.
2. For a verified same-boot session, calculate elapsed duration only from `elapsedRealtime`; moving the device clock forward or backward no longer changes the recorded duration.
3. For a confirmed reboot, use wall-clock elapsed time only as a bounded estimate, capped at the planned total duration. A reboot resets `elapsedRealtime`, so exact cross-boot elapsed time cannot be reconstructed from the current persisted data.
4. If the start boot count was known but the current boot count cannot be read, fail closed for the statistics interval rather than trust mutable wall time.
5. Legacy sessions without monotonic metadata retain a bounded wall-clock fallback. The fallback is capped by the maximum supported session duration.
6. Pomodoro statistics use the planned duration of all focus and break rounds, not the current phase deadline. The same total-duration metadata is passed for manual and scheduled starts.
7. On finish, all statistics clock metadata is removed in the same preferences editor as the existing start marker and finalized counters, preserving the existing idempotent finish behavior.

Pure unit tests cover forward/backward wall-clock changes, reboot fallback, missing boot metadata, invalid monotonic state, and total-duration clamping. An Android instrumentation test covers persistence and one-time cleanup of the new metadata.

**Validation note:** this section records the code change and intended behavior. Build, lint, unit-test, and API 29/35 instrumentation results must be attached to this branch after CI runs. No physical Infinix/XOS test is claimed.

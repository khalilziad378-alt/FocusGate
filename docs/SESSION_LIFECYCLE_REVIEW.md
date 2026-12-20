# FocusGate Session Lifecycle Review

**Branch:** `fix/session-clock-stop-race`  
**Reviewed baseline:** `bcd446c1723677e1f111f5b3a1e986e6da99afc7`  
**Review type:** Static source review only  
**Date:** 2026-12-20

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

## Platform constraints and remaining risks

- Android force-stop is an OS-level stop. FocusGate cannot promise to restart its services or enforce blocking until the user launches it again. This is a platform constraint, not something a receiver can reliably bypass.
- Reboot, force-stop, OEM background restrictions, service revocation, and VPN failure still require device-level validation. Static review cannot prove vendor-specific lifecycle behavior.
- Follow-up hardening on `cf76da297924bb3a611535cc2f6709033b2258d1` updates boot cleanup to detect interrupted sessions from the session-start marker or active-mode marker even when the wall-clock deadline is already absent. It closes any remaining stats marker, clears session metadata, and resets Commitment usage only when the interrupted active mode was strict.
- Follow-up hardening on `6609bcc4941330fec78983fc8515d3dab8c9a41e` applies the same persisted-session detection to global runtime pause, preventing an orphaned statistics start marker from being removed without first recording the interrupted session.
- Follow-up hardening on `9d432221330df9c3fd317d1252f6b8a4ff733e9f` applies persisted-session detection to scheduled profile starts. This also resets stale Commitment usage when replacing an interrupted strict session even if its wall-clock deadline was already cleared.
- The next strict session also resets the usage store before starting. The boot cleanup change has not yet been exercised by an Android instrumentation test or on-device reboot.
- The VPN heartbeat confirms that the TUN worker is alive, not that every DNS packet path or encrypted-DNS bypass is blocked. The implementation itself documents that the known resolver endpoint list is not exhaustive.
- Accessibility readiness is process-local and intentionally fails closed after process death. The UI must continue to communicate unavailable blocking rather than implying protection is active.

## Validation status — latest head

**Validated application head:** `770b29ccaf0ab7feb0ddfe05874d4f15bc185630`  
**Date:** 2026-12-20

- **JVM unit tests:** `testDebugUnitTest` completed successfully inside both emulator workflow jobs before instrumentation.
- **Android instrumentation:** 42/42 tests passed on API 29 and 42/42 passed on API 35. Each matrix job reports 0 failures and 0 skipped tests.
- **Build and lint:** Debug APK build, Debug/Release lint, Release R8 Kotlin metadata verification, and guards rejecting unsigned Release APK/AAB packaging all passed.
- **CodeQL:** Java/Kotlin and GitHub Actions analysis completed successfully.
- **OSV-Scanner:** dependency resolution and lockfile generation succeeded. The uploaded SARIF artifact was inspected directly: 0 rules and 0 results. This records the scanner's result for the resolved dependency set at this head; it is not a guarantee against unknown or unscanned vulnerabilities.
- **CI run references:** Build `50661491513`; emulator tests `50661491312`; CodeQL `50661491354`; OSV `50661491739`.
- **Device validation:** still outstanding. No test has yet been performed on the Infinix Smart 5 / XOS device.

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

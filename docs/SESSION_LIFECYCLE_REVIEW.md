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

## Validation status

- Static review: completed for the original scope; boot cleanup, global-pause cleanup, and scheduled-start cleanup received follow-up source hardening changes on `cf76da297924bb3a611535cc2f6709033b2258d1`, `6609bcc4941330fec78983fc8515d3dab8c9a41e`, and `9d432221330df9c3fd317d1252f6b8a4ff733e9f`.
- JVM tests: present in the branch; no separate JVM test task result is claimed from the recorded workflow runs.
- Android instrumentation tests: baseline run `50598013094` passed on API 29 and API 35 at commit `f30e7e1fac22f7e79fa60597d322a4f7b3d32a32`.
- Build and lint: baseline run `50598013096` passed debug APK build, debug/release lint, Kotlin metadata/R8 verification, and unsigned Release APK/AAB rejection checks at the same baseline commit.
- Latest head validated by GitHub Actions: `80110c3f1a84978a834df5cf68caef3d00707607`. Build/Lint and Release validation run `50603086827` completed successfully. Emulator instrumentation run `50603086811` completed successfully on API 29 and API 35. This includes the newly added `finishCountsAnInterruptedSessionOnlyOnce` instrumentation regression test. The baseline runs are historical and are not used as proof for the latest head.
- Device validation: outstanding, including API 29 and API 35 physical devices, reboot, force-stop, permission revocation, VPN worker termination, and service reconnect.

## Merge recommendation

Do not merge based on this static review alone. Run the JVM and instrumentation suites, resolve any failures, then perform the listed device lifecycle checks. No merge or release was performed as part of this review.

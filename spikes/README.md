# Spikes

**Everything in this folder is disposable.** It is measurement code for [Phase 0](../docs/blueprint/06-phase-0-plan.md) and is removed when Phase 1 starts. The numbers it produces are kept in `docs/reports/phase-0.md`.

Rules:

- Each spike is a self-contained build that does not depend on the product modules, and the product modules never depend on a spike.
- Spike apps use throwaway application ids under `org.opendashboard.spike`.
- Nothing here is meant to be installed for daily use.

| Folder | Spike | Question |
|---|---|---|
| `toolchain-probe/` | 0.1 | Do Kotlin, coroutines and JSON reading run on Android 4.1 and on the head unit? |
| `headunit-probe/` | 0.5 | How does the head unit behave as a home for a third-party launcher? |
| `engine-kmp/` | 0.2 | Can one Kotlin Multiplatform engine serve Android and the browser? |
| `engine-kmp/` | 0.3 | Can text be placed identically on old Android, current Android and browsers? Kept with 0.2 because it uses the miniature engine's font reader. |
| `render-android/` | 0.4 | Is the layer strategy fast enough on the head unit? |

Android spikes are built with the repository's Gradle wrapper:

```
./gradlew -p spikes/toolchain-probe assembleRelease
```

The head-unit sessions are described in [`headunit-probe/SESSION-A.md`](headunit-probe/SESSION-A.md) and [`render-android/SESSION-B.md`](render-android/SESSION-B.md).

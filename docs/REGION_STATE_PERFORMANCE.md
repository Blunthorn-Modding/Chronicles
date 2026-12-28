# Saved Region execution

Saved states keep their existing Region bounds, Start/End files and commands. Existing snapshots do not need to be recaptured for the execution changes described here. A state application still replaces the selected Region's blocks and supported block-entity data, including container contents.

The operator sees the current phase through the existing operation hold: checking terrain, changing blocks, verifying the result and saving. Counts are for the current phase; they can restart when the phase changes. A terrain result is not reported as complete until its recovery, ownership and world-save obligations finish. Missing chunks and conflicting edits still stop the operation rather than silently loading or overwriting terrain.

## Implementation

Capture, direct application, departure-linked application and event Region batches use a shared bounded work policy. Native block-state decoding/encoding is cached for one operation, and immutable ordinary-cell evidence is reused. Mutable block entities and inventories are read afresh; they never enter that cache. Cheap comparisons have a larger position allowance than actual writes, and both are bounded by elapsed server-thread time. Progress updates are throttled.

The persisted snapshot and journal formats are unchanged. Current terrain is captured as fresh before-evidence, so application does not assume the world still matches the saved opposite state. Existing conflict checks, loaded-only access, world-write hooks, managed content reconciliation and durable saves remain in place. In particular, owned sculk observations and the unique Heart policy are retained. The change does not add an Axiom dependency or invoke Journey vessel transfer during an ordinary Region switch.

On Minecraft 1.21.1, selection-tool routing also distinguishes a missing NBT tag from a present string. This prevents the ordinary Region selector from intercepting a saved-state Debug shovel.

## Maintainer verification

Run the Java 21 build for both Minecraft targets with `gradlew.bat build` and `python scripts/verify_source_tracking.py`. Focused pure tests cover state-palette caching, independent read/write/time limits and snapshot evidence/inventory isolation.

`AreaPerformanceTrial` is an opt-in native regression driver. It refuses to modify a normal world: it requires a fresh dedicated loopback server on port 25668, online-mode authentication, an explicit `.area-performance-fixture` marker and a working directory directly under the workspace's `test-runs/region-state-performance/` directory. It is inactive without `CHRONICLE_AREA_PERFORMANCE_TRIAL`.

The driver exercises two 20×20×40 Regions, sparse/dense/no-op changes, two-Region events, heightmaps, skylight, container/sign restoration and item-drop checks. With Journey installed it includes its registered cannon and facing properties. With Quiet Below installed it also verifies owned-sculk removal observations, restoration without invented ownership and the Heart policy. Additional opt-in recovery cases suspend the disposable operation at known boundaries so the host can terminate and restart that child server process. These controls are test-fixture capabilities, not operator settings for ordinary worlds.

The parent workspace's `reports/region-state-performance-2026-12-27/` contains the baseline, native launch scripts, phase counters, source hashes and results. Compare the same fixture, source build, chunk-loading state and machine load. Report terrain-ready time separately from durable completion, and separate native work slices from journal/world-save stalls. Do not equate server-side terrain verification with measured client rendering or production-map acceptance.

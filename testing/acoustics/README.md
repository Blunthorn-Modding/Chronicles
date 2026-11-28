# Disposable acoustic fixture

This separate test mod records generated speech through Simple Voice Chat's actual player microphone routing and a native Minecraft listener. It adds no Last Council gameplay, dependency pin, pack override or production server change.

Target: Minecraft 1.21.10, Fabric Loader 0.19.5, Simple Voice Chat 2.6.22, official Sound Physics Remastered Fabric 1.21.10-1.5.1 (`pDo1ElL2`), Java 21.

The sender is an online Mineflayer player without SVC. SVC's AudioSender API encodes and routes its synthetic microphone normally, including whispering. The listener runs actual SVC and SPR. The test-only OpenAL factory substitutes a private stereo 48 kHz loopback device for the speaker output and retains the ordinary SVC/SPR processing callbacks. A fake silent microphone prevents hardware microphone access. Three-speaker samples use three separate player UUIDs and independent Opus encoders. No user conversations or desktop sound are captured.

## Running locally

Run sequentially from this directory with the shared Java/Gradle toolchain and `GRADLE_USER_HOME` pointing to the workspace cache. The workspace's existing EULA acceptance is required and copied; it is never changed. Only loopback TCP 25575 / UDP 24455 are used. Do not run alongside other native suites using those ports.

1. `python prepare.py` verifies original artifact hashes, creates compile-only manifest-normalized copies and writes ignored machine-local Gradle settings. Class and resource bytes remain unchanged. The dedicated server uses original artifacts; Loom remaps the listener development copies into named mappings.
2. `powershell -NoProfile -ExecutionPolicy Bypass -File generate-speech.ps1` creates speech files directly without playback. Native COM execution may require the normal desktop runtime outside the managed sandbox.
3. `gradle --offline --no-daemon writeClientLaunch remapJar` builds only this fixture, not Chronicle.
4. `python -u run.py` captures 39 base comparisons, ranges and simultaneous voices.
5. `python -u validate_config.py` checks conflicting server/client settings, two client starts with a persisted candidate file, actual door states, shorter voice ranges and disabling effects after use.
6. `python -u extras.py` captures a corner corridor, doors opening during speech and whispering across a door. Completed supplemental captures are reused if an interrupted run is resumed.
7. `python analyze.py` verifies WAV hashes/format/levels and behavioral/config evidence. Its optional spectral measurements use the workspace's existing NumPy at `tools/map-audit-deps`.
8. `python report.py` builds the listening page. Run `python serve_report.py` and open `http://127.0.0.1:8930/` for reliable playback in a browser. The loopback-only report server supports byte-range WAV requests. Alternatively, fully extract the report ZIP before opening its index.html; previews can block relative media.
9. `powershell -NoProfile -ExecutionPolicy Bypass -File cleanup.ps1` validates paths/closed ports/no reparse points and deletes only the disposable runtime. WAVs, reports and source speech remain.

These scripts use the fixed report label `../reports/last-council-acoustics-20261105` and runtime `../test-runs/acoustics-20261105`. Preserve or rename evidence before starting a new full run. `run.py` refuses an existing runtime. No test world belongs in Git.

## Interpreting the results

Use each scene's Off capture as its baseline. The listener faces a different direction relative to the source in some scenes; commanded source/listener coordinates and the two-block wall's distance also differ. Whole-file RMS includes variable lead-in and reverb tail, so it supports large differences, not hundredths of a dB. Supplemental captures include the observed listener position.

The initial voice ranges were 48 normal / 24 whisper. The proposed ranges are 24 / 8. SVC's normal audio model maintains full level within half the range, then fades to zero at the full range. Packets can arrive after their audio becomes inaudible. A packet count therefore does not prove a private room.

The candidate reduces reverb gain to 0.35 and increases block absorption to 2.0 and the non-full-block occlusion factor to 1.0. Other acoustic parameters stay at the mod defaults. The preset is a candidate for listening review, not a claim of human speech privacy or final palace suitability. It affects world sounds too; these recordings test voice.

The timing is SVC's whole OpenAL write, including SPR, on this machine. It is not server CPU, game frame time or a realistic many-client benchmark. Frequency-band measurements describe recorded output; they do not grade intelligibility. No actual microphone, final palace, remote network or different sound device was tested.

Generated artifacts include the original resolved harness failures and the corrected follow-up evidence. The discarded first probe had audio disabled by config migration. Later harness-only issues involved shutdown acknowledgment, a bot's stdin keeping Node alive and a transient Windows command-file lock; fixes did not change SPR or SVC production code.

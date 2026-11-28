# Sound Physics experiment ? 5 November 2026

The owner authorized acoustic tests and samples. The experiment is complete technically; the voice policy and mandatory dependency remain pending listening review. No Last Council gameplay, production config, client pack or release was changed.

56 generated-speech recordings are in the [offline comparison page](../../../../reports/last-council-acoustics-20261105/index.html). The reusable isolated fixture lives in `testing/acoustics`; see its README for exact commands and limits.

Versions: Minecraft 1.21.10, Fabric Loader 0.19.5, SVC 2.6.22, official SPR Fabric 1.21.10-1.5.1 (`pDo1ElL2`). Original hashes were checked. One native listener received generated SVC microphone traffic from up to three separate simulated Minecraft players. OpenAL loopback captured output without microphone/desktop recording.

Observed: server reverb/absorption settings did not override client settings; a client file survived two fresh starts. A candidate at reverb gain 0.35 / absorption 2.0 / non-full factor 1.0 produced about 9 dB closed/open-door separation in the fixture, versus about 3 dB with defaults. Thin-wall speech remains present. A corner with an open route still carries speech. Current SVC 48/24 ranges plateau to about 24/12; proposed 24/8 ranges plateau to about 12/4. Audibility cutoffs were verified at 25 normal / 9 whisper for the proposed ranges.

Verification: standalone offline Loom build, native capture/config-restart/supplemental passes, WAV hash/PCM/non-clipping checks and 16 behavior/config assertions. Detailed statuses, intermediate resolved harness failures, measurements and limits stay in the generated report. The world is disposable and is removed after recording.

These findings support a listening review of the supplied candidate, not room privacy or final-map acceptance. Final palace geometry/materials, human intelligibility, broader world audio, and realistic remote group performance remain unverified. Keep LC-10's policy choice pending.

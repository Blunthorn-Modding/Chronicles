#!/usr/bin/env python3
"""Build an offline, static listening report from an acoustics fixture run."""

from __future__ import annotations

import argparse
import html
import json
import math
from pathlib import Path, PurePosixPath
from typing import Any


HERE = Path(__file__).resolve().parent
WORK = HERE.parents[2]
DEFAULT_REPORT = WORK / "reports" / "last-council-acoustics-20261105"
PROFILES = ("off", "default", "council")
PROFILE_LABELS = {
    "off": "Off",
    "default": "Default",
    "council": "Council",
}
CORE_SCENES = (
    "same-room",
    "stone-wall-1",
    "door-closed",
    "door-open",
    "stone-wall-2",
    "wood-wall",
    "council-hall",
    "outdoors-12",
)


def esc(value: Any) -> str:
    return html.escape("" if value is None else str(value), quote=True)


def read_json(path: Path, fallback: Any) -> Any:
    try:
        return json.loads(path.read_text(encoding="utf-8-sig"))
    except (OSError, UnicodeError, json.JSONDecodeError):
        return fallback


def coordinate_text(value: Any) -> str:
    if isinstance(value, (list, tuple)):
        return ", ".join(str(part) for part in value)
    return "" if value is None else str(value)


def distance_text(speaker: Any, listener: Any) -> str:
    try:
        a = [float(v) for v in coordinate_text(speaker).split()]
        b = [float(v) for v in coordinate_text(listener).split()]
        if len(a) != 3 or len(b) != 3:
            return "-"
        return f"{math.dist(a, b):.2f} blocks"
    except (TypeError, ValueError):
        return "-"


def safe_audio_src(value: Any) -> str | None:
    """Keep audio links local and relative to the report directory."""
    if not isinstance(value, str) or not value.strip():
        return None
    path = PurePosixPath(value.replace("\\", "/"))
    if path.is_absolute() or any(part in ("", ".", "..") for part in path.parts):
        return None
    return path.as_posix()


def metric(value: Any, suffix: str = "") -> str:
    if value is None:
        return "-"
    try:
        number = float(value)
    except (TypeError, ValueError):
        return esc(value)
    if not math.isfinite(number):
        return "-"
    rendered = f"{number:.2f}".rstrip("0").rstrip(".")
    return rendered + suffix


def observations(row: dict[str, Any]) -> str:
    capture = row.get("capture")
    data = capture.get("observations") if isinstance(capture, dict) else None
    if not isinstance(data, dict):
        return "-"
    received = data.get("received_frames")
    processed = data.get("processed_frames")
    mean = data.get("mean_ms")
    maximum = data.get("max_ms")
    if all(value is None for value in (received, processed, mean, maximum)):
        return "-"
    return (
        f"received / processed {esc(received if received is not None else '-')} / "
        f"{esc(processed if processed is not None else '-')} frames; "
        f"mean / max {metric(mean, ' ms')} / {metric(maximum, ' ms')}"
    )


def source_links(report_dir: Path) -> str:
    metadata = read_json(report_dir / "source" / "metadata.json", [])
    links = []
    if isinstance(metadata, list):
        for item in metadata:
            if not isinstance(item, dict):
                continue
            src = safe_audio_src(f"source/{item.get('file', '')}")
            if src:
                label = item.get("voice") or item.get("file") or src
                links.append(
                    f'<li><a href="{esc(src)}">{esc(label)}</a>'
                    f' <span class="muted">({esc(item.get("format", "WAV"))})</span></li>'
                )
    if not links:
        links = [
            '<li><a href="source/hazel.wav">Hazel dry source WAV</a></li>',
            '<li><a href="source/zira.wav">Zira dry source WAV</a></li>',
        ]
    return "\n".join(links)


def audio_cell(row: dict[str, Any], index: int) -> str:
    src = safe_audio_src(row.get("file"))
    if not src:
        return '<span class="muted">No audio file recorded</span>'
    return (
        f'<audio controls preload="metadata" data-player="{index}" '
        f'aria-label="Play {esc(row.get("profile", "profile"))} capture '
        f'for {esc(row.get("scene", "scene"))}"><source src="{esc(src)}" type="audio/wav">'
        "Your browser cannot play this WAV file.</audio> "
        f'<a class="download" href="{esc(src)}" download>Download</a>'
        '<span class="audio-error" role="status" hidden>Audio could not load here. '
        'Open the <a href="http://127.0.0.1:8930/" target="_blank" rel="noopener">local listening page</a> '
        'or extract the ZIP and open index.html in your browser.</span>'
    )


def row_by_profile(rows: list[dict[str, Any]], profile: str) -> dict[str, Any] | None:
    return next((row for row in rows if row.get("profile") == profile), None)


def scene_table(scene: str, rows: list[dict[str, Any]], start_index: int) -> tuple[str, int]:
    exemplar = rows[0] if rows else {}
    speaker = exemplar.get("speaker")
    listener = exemplar.get("listener")
    coords = (
        f'Speaker <code>{esc(coordinate_text(speaker))}</code> -> '
        f'listener <code>{esc(coordinate_text(listener))}</code>'
        if speaker is not None or listener is not None
        else "Coordinates not recorded"
    )
    ranges = exemplar.get("voice_ranges", {})
    range_note = f"Normal / whisper limits: {ranges.get('normal', '?')} / {ranges.get('whisper', '?')} blocks"
    entries = []
    for profile in PROFILES:
        row = row_by_profile(rows, profile)
        label = PROFILE_LABELS[profile]
        if row is None:
            entries.append(
                f'<tr><th scope="row"><span class="profile {profile}">{label}</span></th>'
                '<td colspan="5" class="muted">Not captured in this run</td></tr>'
            )
            continue
        index = start_index
        start_index += 1
        entries.append(
            f'<tr><th scope="row"><span class="profile {profile}">{label}</span></th>'
            f'<td>{audio_cell(row, index)}</td>'
            f'<td>{metric(row.get("dbfs"), " dBFS")}</td>'
            f'<td>{observations(row)}</td>'
            f'<td>{metric(row.get("seconds"), " s")}</td>'
            f'<td class="file">{esc(row.get("file", "-"))}</td></tr>'
        )
    table = (
        f'<section class="scene"><div class="scene-heading"><h3>{esc(scene.replace("-", " ").title())}</h3>'
        f'<p>{coords}  /  distance {distance_text(speaker, listener)}</p></div>'
        '<div class="table-wrap"><table><thead><tr><th>Profile</th><th>Listening capture</th>'
        '<th>RMS level</th><th>Voice pipeline observations</th><th>Duration</th><th>File</th></tr></thead>'
        f'<tbody>{"".join(entries)}</tbody></table></div></section>'
    )
    return table, start_index


def scene_distance(scene: str) -> tuple[int, str] | None:
    prefix = "outdoors-normal-"
    if scene.startswith(prefix):
        try:
            return int(scene[len(prefix) :]), "normal"
        except ValueError:
            return None
    return None


def whisper_distance(scene: str) -> tuple[int, str] | None:
    prefix = "outdoors-whisper-"
    if scene.startswith(prefix):
        try:
            return int(scene[len(prefix) :]), "whisper"
        except ValueError:
            return None
    return None


def render(report_dir: Path) -> str:
    results = read_json(report_dir / "results.json", [])
    status = read_json(report_dir / "run-status.json", {})
    rows = [row for row in results if isinstance(row, dict)] if isinstance(results, list) else []
    grouped: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        scene = str(row.get("scene", "unknown"))
        grouped.setdefault(scene, []).append(row)

    status_value = str(status.get("result", "No run status")) if isinstance(status, dict) else "No run status"
    status_class = "pass" if status_value.upper() == "PASS" else "other"
    status_detail = ""
    if isinstance(status, dict) and status.get("error"):
        status_detail = f'<p class="status-error">{esc(status["error"])}</p>'
    route = status.get("route") if isinstance(status, dict) else None
    route_html = f'<p><strong>Processing route:</strong> {esc(route)}</p>' if route else ""
    limitations = status.get("limitations", []) if isinstance(status, dict) else []
    limitations_html = ""
    if isinstance(limitations, list) and limitations:
        limitations_html = "<ul>" + "".join(f"<li>{esc(item)}</li>" for item in limitations) + "</ul>"

    index = 0
    core_html = []
    for scene in CORE_SCENES:
        if scene in grouped:
            piece, index = scene_table(scene, grouped[scene], index)
            core_html.append(piece)

    range_html = []
    for title, resolver in (("Normal range", scene_distance), ("Whisper routing range", whisper_distance)):
        matches = []
        for scene, scene_rows in grouped.items():
            parsed = resolver(scene)
            if parsed is not None:
                matches.append((parsed[0], scene, scene_rows))
        matches.sort(key=lambda entry: entry[0])
        if matches:
            range_html.append(f'<h3 class="range-heading">{title}</h3>')
            range_html.append(
                '<p class="muted">Whisper mode uses the same generated source speech at the whisper '
                'routing range; it is not a human whispered performance.</p>'
                if title == "Whisper routing range"
                else ""
            )
            for _, scene, scene_rows in matches:
                piece, index = scene_table(scene, scene_rows, index)
                range_html.append(piece)

    hall_html = []
    if "hall-three-speakers" in grouped:
        hall_html.append(
            '<p class="muted">Three simulated Minecraft-player microphone streams overlap in this scene.</p>'
        )
        piece, index = scene_table("hall-three-speakers", grouped["hall-three-speakers"], index)
        hall_html.append(piece)

    known = set(CORE_SCENES) | {"hall-three-speakers"}
    other_scenes = [scene for scene in grouped if scene not in known and scene_distance(scene) is None and whisper_distance(scene) is None]
    other_html = []
    for scene in sorted(other_scenes):
        piece, index = scene_table(scene, grouped[scene], index)
        other_html.append(piece)

    no_rows = '<p class="empty">No capture rows are available yet. This page reports data only after results.json contains rows.</p>' if not rows else ""
    return f'''<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Last Council acoustics  /  listening report</title>
  <style>
    :root {{ color-scheme: light dark; --bg:#111820; --panel:#1a2530; --line:#33424e; --ink:#eef4f6; --muted:#b5c2c8; --accent:#86d3c1; --off:#b8c1c6; --default:#9cc7ee; --council:#e8c585; }}
    @media (prefers-color-scheme: light) {{ :root {{ color-scheme:light; --bg:#f3f6f6; --panel:#fff; --line:#d3dddf; --ink:#17252b; --muted:#52666f; --accent:#087b69; --off:#51616a; --default:#17669c; --council:#8a5a05; }} }}
    * {{ box-sizing:border-box; }} body {{ margin:0; background:var(--bg); color:var(--ink); font:16px/1.5 system-ui,-apple-system,"Segoe UI",sans-serif; }}
    main {{ max-width:1400px; margin:auto; padding:clamp(1rem,3vw,2.5rem); }} h1,h2,h3 {{ line-height:1.2; }} h1 {{ margin:.2rem 0 .5rem; font-size:clamp(1.8rem,4vw,2.8rem); }} h2 {{ margin:2.4rem 0 1rem; font-size:1.45rem; }} h3 {{ margin:.2rem 0; font-size:1.08rem; }} p {{ margin:.45rem 0; }}
    .eyebrow {{ color:var(--accent); text-transform:uppercase; letter-spacing:.12em; font-size:.76rem; font-weight:700; }} .muted, .scene-heading p {{ color:var(--muted); }}
    .intro,.status,.scene {{ background:var(--panel); border:1px solid var(--line); border-radius:14px; }} .intro {{ padding:1.2rem 1.4rem; margin:1.4rem 0; }} .status {{ display:flex; gap:.8rem; align-items:center; padding:.8rem 1rem; flex-wrap:wrap; }}
    .badge,.profile {{ display:inline-block; border-radius:999px; font-size:.78rem; font-weight:700; padding:.2rem .65rem; }} .badge.pass {{ background:#145c49; color:#e4fff4; }} .badge.other {{ background:#564117; color:#fff3d3; }} .status-error {{ flex-basis:100%; color:#ffadad; overflow-wrap:anywhere; }}
    .config {{ display:grid; grid-template-columns:repeat(auto-fit,minmax(220px,1fr)); gap:.7rem; margin-top:.9rem; }} .config div {{ border-left:3px solid var(--accent); padding:.25rem .75rem; }}
    .scene {{ margin:1rem 0; overflow:hidden; }} .scene-heading {{ padding:1rem 1.1rem .55rem; }} .table-wrap {{ overflow-x:auto; }} table {{ border-collapse:collapse; min-width:900px; width:100%; }} th,td {{ text-align:left; vertical-align:middle; border-top:1px solid var(--line); padding:.7rem .8rem; }} thead th {{ color:var(--muted); font-size:.78rem; font-weight:650; }} tbody th {{ width:105px; }} .profile.off {{ color:var(--off); border:1px solid currentColor; }} .profile.default {{ color:var(--default); border:1px solid currentColor; }} .profile.council {{ color:var(--council); border:1px solid currentColor; }}
    audio {{ width:min(300px,45vw); min-width:190px; height:40px; vertical-align:middle; }} .download {{ margin-left:.25rem; white-space:nowrap; }} a {{ color:var(--accent); }} .file {{ color:var(--muted); font: .78rem ui-monospace,monospace; }} code {{ overflow-wrap:anywhere; }} .range-heading {{ margin:1.6rem 0 .3rem; }} .empty {{ padding:1rem; border:1px dashed var(--line); border-radius:10px; }}
    footer {{ margin-top:3rem; border-top:1px solid var(--line); padding:1rem 0; color:var(--muted); font-size:.9rem; }}
    @media(max-width:600px) {{ main {{ padding:1rem .75rem; }} audio {{ width:220px; }} }}
  </style>
</head>
<body>
<main>
  <p class="eyebrow">Offline listening comparison</p>
  <h1>Last Council acoustics</h1>
  <p class="playback-help">If this file preview cannot play audio, use the <a href="http://127.0.0.1:8930/" target="_blank" rel="noopener">local listening page</a>. Downloaded ZIP files must be fully extracted before opening index.html.</p>
  <div class="status"><span class="badge {status_class}">{esc(status_value)}</span><span>{len(rows)} result row(s)</span>{route_html}{status_detail}</div>
  <section class="intro" aria-labelledby="about-heading">
    <h2 id="about-heading">How to read this report</h2>
    <p>Each capture uses generated SAPI speech through the real processing route. The test has one native listener and simulated Minecraft-player microphones; it is not a final-map or human-intelligibility assessment.</p>
    <p>Whisper mode uses the same source speech at whisper routing range. It is not a human whispered performance. Playback uses the browser's normal volume setting (1.0); the report does not normalize captures.</p>
    <div class="config"><div><strong>Council candidate</strong><br>0.35 reverb gain  /  2.0 block absorption  /  1.0 non-full-block factor</div><div><strong>Existing defaults</strong><br>1.0 reverb gain  /  1.0 block absorption  /  0.25 non-full-block factor</div></div>
    <p class="muted">These parameter values are provisional candidates. No result or listening conclusion is inferred from missing rows.</p>
    <p><strong>Suggested listening order:</strong> compare Door Closed and Door Open under Default and Council; then the current outdoor whisper at 12 blocks against the tuned whisper at 9 blocks (silent). Corner and moving-door scenes are below.</p>
    <p>Current voice range was 48 normal / 24 whisper. Supplemental tuned-range, restart, corridor and moving-door clips use 24 normal / 8 whisper. Source positions are commanded fixture coordinates; compare profiles within the same scene. <a href="README.md">Findings and config instructions</a> ? <a href="configs/soundphysics.properties" download>Client acoustic preset</a> ? <a href="configs/voicechat-server-range-overrides.properties" download>Server range overrides</a></p>
    <h3>Dry generated source WAVs</h3><ul>{source_links(report_dir)}</ul>
    {limitations_html}
  </section>
  {no_rows}
  <h2>Room, wall and door scenes</h2>
  {''.join(core_html) if core_html else '<p class="muted">No rows for these scenes.</p>'}
  <h2>Outdoor range</h2>
  {''.join(range_html) if range_html else '<p class="muted">No range captures are available.</p>'}
  <h2>Three-speaker hall scene</h2>
  {''.join(hall_html) if hall_html else '<p class="muted">No three-speaker hall capture is available.</p>'}
  {('<h2>Other recorded scenes</h2>' + ''.join(other_html)) if other_html else ''}
  <footer>Generated locally from results.json and run-status.json. Use the local listening link for preview playback, or fully extract the ZIP and open index.html in a browser.</footer>
</main>
<script>
  // Keep the comparison volume consistent and allow only one sample to play at once.
  const players = Array.from(document.querySelectorAll('audio'));
  for (const player of players) {{
    player.volume = 1;
    const showError = () => {{
      const message = player.parentElement.querySelector('.audio-error');
      if (message) message.hidden = false;
    }};
    player.addEventListener('error', showError);
    const source = player.querySelector('source');
    if (source) source.addEventListener('error', showError);
    player.addEventListener('play', () => {{
      for (const other of players) if (other !== player) other.pause();
    }});
  }}
</script>
</body>
</html>
'''


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report-dir", type=Path, default=DEFAULT_REPORT)
    parser.add_argument("--output", type=Path, default=None)
    args = parser.parse_args()
    report_dir = args.report_dir.resolve()
    output = (args.output or report_dir / "index.html").resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(render(report_dir), encoding="utf-8")
    print(f"Wrote offline listening report: {output}")


if __name__ == "__main__":
    main()

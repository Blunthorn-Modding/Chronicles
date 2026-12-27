"""Validated release inputs and artifacts; no publication side effects."""
from __future__ import annotations

import hashlib
import json
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

TARGETS = ("1.21.1", "1.21.10")
CORE_REPOSITORY = "Blunthorn-Modding/Chronicles"
CORE_PROJECT = "1IxL1QzA"
PROJECTS = {
    CORE_REPOSITORY: ("chronicle_core", "Chronicle Core", CORE_PROJECT, "chronicles"),
    "Blunthorn-Modding/Chronicles-The-Last-Council": ("last_council", "The Last Council", "v5JvTWLU", "the-last-council"),
    "Blunthorn-Modding/Chronicles-The-Quite-Below": ("quiet_below", "The Quiet Below", "WY31WZ6A", "the-quiet-below"),
    "Blunthorn-Modding/Chronicles-Journey": ("chronicle_journey", "Chronicle Journey", None, "chronicle-journey"),
}
VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+(?:[-+][A-Za-z0-9][A-Za-z0-9._-]*)?")
SHA = re.compile(r"[0-9a-f]{40}")
INTERNAL_PROSE = re.compile(
    r"AI[- ](?:generated|assisted|development)|\bCodex\b|\b(?:Java|unit|native) (?:tests?|checks?) (?:passed|pass)|"
    r"\b[0-9,]+ (?:passing tests|tests passed|native checks)|\bPR #[0-9]+|"
    r"gameplay-reviewed|verified source (?:tree|commit)|reports[/\\]|\bverification evidence\b", re.I
)
MAX_FILE = 256 * 1024 * 1024


class ReleaseError(Exception):
    """An actionable failure which is safe to show in a workflow log."""


def require(condition, message):
    if not condition:
        raise ReleaseError(message)


def properties(path):
    return {k.strip(): v.strip() for line in Path(path).read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.lstrip().startswith("#") and "=" in line
            for k, v in [line.split("=", 1)]}


def git(root, *args):
    root = Path(root).resolve()
    result = subprocess.run(["git", "-c", "safe.directory=" + root.as_posix(), "-C", str(root), *args],
                            capture_output=True, text=True, timeout=60)
    require(result.returncode == 0, "Git source validation failed: " + " ".join(args[:2]))
    return result.stdout.strip()


def controlled(root, relative):
    root = Path(root).resolve()
    require(isinstance(relative, str) and relative and not Path(relative).is_absolute(), "Use a repository-relative release file.")
    result = root / relative
    require(not any(p == ".." for p in Path(relative).parts), "Release files cannot escape their repository.")
    require(result.resolve().is_relative_to(root) and not result.is_symlink(), "Release file must remain inside its repository.")
    return result


def notes(text):
    require(isinstance(text, str) and 0 < len(text.strip()) <= 60000, "Write a non-empty version changelog (at most 60,000 characters).")
    require(not INTERNAL_PROSE.search(text), "Release notes contain internal development or verification prose. Follow docs/RELEASE_NOTES.md; put evidence in docs/VERIFICATION.md.")
    require(not re.search(r"\]\((?!https?://|#|mailto:)[^)]+\)", text),
            "Public release notes need complete change text and absolute documentation links, not a relative-link wrapper.")
    return text.strip() + "\n"


def configuration(root, repository, project_override=""):
    require(repository in PROJECTS, "This workflow supports only the four Chronicle repositories.")
    root = Path(root)
    config = json.loads((root / ".github/modrinth-release.json").read_text(encoding="utf-8"))
    require(set(config) == {"schema", "repository", "project", "core_source_ref", "changelog"} and config["schema"] == 1,
            "Unsupported .github/modrinth-release.json schema.")
    require(config["repository"] == repository, "Release configuration belongs to a different repository.")
    mod, title, known_id, slug = PROJECTS[repository]
    identifier = project_override or config["project"]
    require(identifier == known_id if known_id else bool(re.fullmatch(r"[A-Za-z0-9_-]{1,96}", identifier or "")),
            "Use this repository's configured Modrinth project ID or Journey project slug.")
    props = properties(root / "gradle.properties")
    version = props.get("mod_version", "")
    require(bool(VERSION.fullmatch(version)), "mod_version must be a release version.")
    core_version = ""
    if repository == CORE_REPOSITORY:
        require(config["core_source_ref"] is None, "Core does not require another Core source checkout.")
    else:
        core_version = props.get("core_version", "")
        require(bool(VERSION.fullmatch(core_version)) and props.get("core_dependency") == "=" + core_version,
                "Companions must retain an exact matching Core build/runtime pin.")
        require(bool(SHA.fullmatch(config["core_source_ref"] or "")), "Pin core_source_ref to the immutable commit for the required Core version.")
    changelogs = {}
    for mc in TARGETS:
        changelog = controlled(root, config["changelog"].format(version=version, minecraft=mc))
        require(changelog.is_file(), "The selected version needs its committed changelog for Minecraft " + mc + ".")
        notes(changelog.read_text(encoding="utf-8"))
        changelogs[mc] = changelog
        target = properties(root / "versions" / mc / "gradle.properties")
        require(target.get("minecraft_version") == mc, "Minecraft target configuration differs from the release target.")
    return {"repository": repository, "mod": mod, "title": title, "project": identifier,
            "version": version, "core_version": core_version, "core_source_ref": config["core_source_ref"],
            "changelogs": changelogs}


def context(root, repository, ref, publishing=False, project_override=""):
    config = configuration(root, repository, project_override)
    sha = git(root, "rev-parse", "HEAD")
    require(bool(SHA.fullmatch(sha)), "Source checkout has no immutable commit.")
    if publishing:
        tag = ref.removeprefix("refs/tags/")
        require(tag == "v" + config["version"], "Publish from the matching v<mod_version> tag; branches and arbitrary commits are dry-run inputs only.")
        require(git(root, "rev-parse", "refs/tags/" + tag + "^{commit}") == sha, "Release tag differs from the checked-out source.")
        git(root, "merge-base", "--is-ancestor", sha, "origin/main")
        require(not re.search(r"(?:dev|snapshot)", config["version"], re.I), "Development versions cannot be published.")
    return {**config, "source_sha": sha}


def verify_core(root, expected_version, expected_ref):
    require(bool(SHA.fullmatch(expected_ref or "")), "Core source must use an immutable commit.")
    require(git(root, "rev-parse", "HEAD") == expected_ref, "Core source checkout differs from the pinned commit.")
    require(properties(Path(root) / "gradle.properties").get("mod_version") == expected_version,
            "Pinned Core source has the wrong version. Update its source reference only with an intentional Core dependency upgrade.")


def hashes(path):
    path = Path(path)
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= MAX_FILE, "Missing, linked or oversized release file.")
    data = path.read_bytes()
    return {"sha256": hashlib.sha256(data).hexdigest(), "sha512": hashlib.sha512(data).hexdigest()}


def check_jar(path, mod, version, mc, core_version):
    require(mc in TARGETS, "Unsupported Minecraft target.")
    hashes(path)
    with zipfile.ZipFile(path) as jar:
        require(jar.namelist().count("fabric.mod.json") == 1 and jar.getinfo("fabric.mod.json").file_size < 65536,
                "Release jar needs one bounded Fabric metadata file.")
        metadata = json.loads(jar.read("fabric.mod.json"))
        require(metadata.get("id") == mod and metadata.get("version") == version, "Jar identity/version does not match the release.")
        require(metadata.get("depends", {}).get("minecraft") == mc, "Jar belongs to another Minecraft target.")
        if mod != "chronicle_core":
            require(metadata["depends"].get("chronicle_core") == "=" + core_version, "Jar has the wrong Core runtime dependency.")
            require(not any(n.startswith("io/github/chronicle/core/") for n in jar.namelist()), "A companion must not bundle Core classes.")


def test_counts(directory):
    counts = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
    for path in Path(directory).glob("TEST-*.xml"):
        xml = ET.parse(path).getroot()
        for key in counts:
            counts[key] += int(xml.get(key, 0))
    require(counts["tests"] > 0 and counts["failures"] == counts["errors"] == 0, "Release target needs passing Java test results.")
    return counts


def make_plan(root, repository, source_sha, mc, channel, output, project_override=""):
    config = configuration(root, repository, project_override)
    require(git(root, "rev-parse", "HEAD") == source_sha, "Source changed after preflight.")
    git(root, "diff", "--exit-code", "HEAD")
    require(channel in ("alpha", "beta", "release"), "Choose an explicit Modrinth release channel.")
    require(mc in TARGETS, "Unsupported Minecraft target.")
    root, output = Path(root), Path(output)
    filename = f"{config['mod']}-mc{mc}-{config['version']}.jar"
    jar = root / "versions" / mc / "build/libs" / filename
    check_jar(jar, config["mod"], config["version"], mc, config["core_version"])
    sources = jar.with_name(jar.stem + "-sources.jar")
    hashes(sources)
    require(not output.exists(), "Use a fresh release artifact directory.")
    output.mkdir(parents=True)
    files = []
    for path, kind in ((jar, "mod"), (sources, "sources")):
        shutil.copyfile(path, output / path.name)
        files.append({"name": path.name, "kind": kind, "bytes": path.stat().st_size, "hashes": hashes(path)})
    (output / "CHANGELOG.md").write_text(notes(config["changelogs"][mc].read_text(encoding="utf-8")), encoding="utf-8")
    plan = {"schema": 1, **{k: config[k] for k in ("repository", "mod", "title", "project", "version", "core_version", "core_source_ref")},
            "source_sha": source_sha, "minecraft": mc, "channel": channel, "files": files,
            "tests": test_counts(root / "versions" / mc / "build/test-results/test")}
    (output / "plan.json").write_text(json.dumps(plan, indent=2) + "\n", encoding="utf-8")
    (output / "SHA256SUMS").write_text("".join(f"{f['hashes']['sha256']}  {f['name']}\n" for f in files), encoding="utf-8")
    return plan


def load_plan(path, repository, source_sha, version, core_version, project):
    path = Path(path)
    require(path.is_file() and not path.is_symlink() and path.stat().st_size < 65536, "Invalid release plan file.")
    plan = json.loads(path.read_text(encoding="utf-8"))
    require(plan.get("schema") == 1 and repository in PROJECTS and plan.get("repository") == repository,
            "Release artifact belongs to another repository.")
    require(plan.get("source_sha") == source_sha and plan.get("version") == version and plan.get("core_version") == core_version
            and plan.get("project") == project and plan.get("mod") == PROJECTS[repository][0]
            and plan.get("title") == PROJECTS[repository][1], "Release artifact differs from the preflight source/configuration.")
    require(plan.get("minecraft") in TARGETS and plan.get("channel") in ("alpha", "beta", "release"), "Invalid target or release channel.")
    require(plan.get("tests", {}).get("tests", 0) > 0 and plan["tests"].get("failures") == 0 and plan["tests"].get("errors") == 0,
            "Artifact has no passing test evidence.")
    require(len(plan.get("files", [])) == 2 and {f["kind"] for f in plan["files"]} == {"mod", "sources"}, "Expected runtime and source jars.")
    for f in plan["files"]:
        require(Path(f["name"]).name == f["name"] and "/" not in f["name"] and "\\" not in f["name"], "Invalid artifact filename.")
        local = controlled(path.parent, f["name"])
        require(hashes(local) == f["hashes"] and local.stat().st_size == f["bytes"], "Release artifact hash/size changed.")
        expected = f"{plan['mod']}-mc{plan['minecraft']}-{version}" + ("-sources.jar" if f["kind"] == "sources" else ".jar")
        require(f["name"] == expected, "Artifact filename does not match its target and version.")
        if f["kind"] == "mod":
            check_jar(local, plan["mod"], version, plan["minecraft"], core_version)
    plan["changelog"] = notes(controlled(path.parent, "CHANGELOG.md").read_text(encoding="utf-8"))
    plan["directory"] = path.parent
    return plan

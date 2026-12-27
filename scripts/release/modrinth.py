"""Modrinth API v2 publication. Only the selected project's versions are written."""
from __future__ import annotations

import json
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

from release_lib import CORE_PROJECT, PROJECTS, TARGETS, ReleaseError, require

FABRIC_API = "P7dR8mSH"


class UncertainUpload(ReleaseError):
    pass


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise ReleaseError("Unexpected Modrinth API redirect; credentials were not forwarded.")


class Api:
    def __init__(self, token="", sleep=time.sleep):
        self.token, self.sleep = token, sleep
        self.opener = urllib.request.build_opener(NoRedirect())

    def request(self, method, path, body=None, content_type=None):
        require(method in ("GET", "POST") and path.startswith("/") and not path.startswith("//"), "Invalid API operation.")
        headers = {"User-Agent": "Blunthorn-Modding/independent-modrinth-release", "Accept": "application/json"}
        if self.token:
            headers["Authorization"] = self.token
        if content_type:
            headers["Content-Type"] = content_type
        attempts = 3 if method == "GET" else 1
        for attempt in range(attempts):
            request = urllib.request.Request("https://api.modrinth.com/v2" + path, data=body, headers=headers, method=method)
            try:
                with self.opener.open(request, timeout=45) as response:
                    raw = response.read(10 * 1024 * 1024 + 1)
                    require(len(raw) <= 10 * 1024 * 1024, "Modrinth response exceeded its limit.")
                    return json.loads(raw)
            except urllib.error.HTTPError as error:
                error.close()
                if method == "POST" and error.code >= 500:
                    raise UncertainUpload("Upload response was uncertain; checking for a completed version before retrying.") from None
                if method == "GET" and (error.code == 429 or error.code >= 500) and attempt + 1 < attempts:
                    try:
                        delay = int(error.headers.get("Retry-After", 2 ** attempt))
                    except (ValueError, TypeError):
                        delay = 2 ** attempt
                    self.sleep(max(1, min(30, delay)))
                    continue
                explanations = {401: "Check MODRINTH_TOKEN.", 403: "Check token scopes and project upload permissions.",
                                404: "Check the project ID/slug and owner-token access to private projects.",
                                429: "Rate limited; retry the workflow after the server's wait period."}
                raise ReleaseError(f"Modrinth returned HTTP {error.code}. " + explanations.get(error.code, "Review the release configuration; no existing version was replaced.")) from None
            except (urllib.error.URLError, TimeoutError, OSError):
                if method == "POST":
                    raise UncertainUpload("Upload connection was interrupted; its outcome must be reconciled.") from None
                if attempt + 1 == attempts:
                    raise ReleaseError("Modrinth could not be reached after three bounded read attempts.") from None
                self.sleep(2 ** attempt)

    def create(self, data, files):
        require(bool(self.token), "Set the MODRINTH_TOKEN repository secret before publishing.")
        boundary = "chronicle-" + uuid.uuid4().hex
        chunks = []
        chunks.append(f'--{boundary}\r\nContent-Disposition: form-data; name="data"\r\nContent-Type: application/json\r\n\r\n'.encode())
        chunks.extend((json.dumps(data).encode(), b"\r\n"))
        for part, path in files.items():
            chunks.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{part}"; filename="{path.name}"\r\nContent-Type: application/java-archive\r\n\r\n'.encode())
            chunks.extend((path.read_bytes(), b"\r\n"))
        chunks.append(f"--{boundary}--\r\n".encode())
        return self.request("POST", "/version", b"".join(chunks), "multipart/form-data; boundary=" + boundary)


def identifier(value):
    require(isinstance(value, str) and value and len(value) <= 96 and all(c.isascii() and (c.isalnum() or c in "-_") for c in value),
            "Modrinth returned an invalid project/version identifier.")
    return urllib.parse.quote(value, safe="")


def project(api, value, ready=True):
    result = api.request("GET", "/project/" + identifier(value))
    identifier(result.get("id")); identifier(result.get("slug"))
    require(result.get("id") == value or result.get("slug") == value, "Modrinth resolved a different project.")
    if ready:
        require(result.get("status") in ("approved", "unlisted"),
                "This Modrinth project is not ready for publication (it may be awaiting moderation). Other repositories release independently; retry this project's workflow once it is ready.")
    return result


def versions(api, project_id, mc):
    query = urllib.parse.urlencode({"game_versions": json.dumps([mc]), "loaders": json.dumps(["fabric"])})
    result = api.request("GET", "/project/" + identifier(project_id) + "/version?" + query)
    require(isinstance(result, list), "Invalid Modrinth version listing.")
    return result


def slot(api, project_id, version, mc):
    candidates = [v for v in versions(api, project_id, mc)
                  if v.get("version_number") == version and mc in v.get("game_versions", []) and "fabric" in v.get("loaders", [])]
    require(len(candidates) <= 1, f"Ambiguous existing {version} release for Minecraft {mc}; resolve it on Modrinth before publishing.")
    if not candidates:
        return None
    found = candidates[0]
    require(found.get("project_id") == project_id and found.get("game_versions") == [mc] and found.get("loaders") == ["fabric"],
            "Existing version spans different Minecraft/loader targets; it will not be overwritten.")
    require(found.get("status") in ("listed", "unlisted"), "Existing version is not available for dependency resolution/publication.")
    identifier(found.get("id"))
    return found


def dependencies(api, plan, voice_id):
    result = [{"project_id": FABRIC_API, "dependency_type": "required"},
              {"project_id": voice_id, "dependency_type": "optional"}]
    if plan["mod"] != "chronicle_core":
        core = slot(api, CORE_PROJECT, plan["core_version"], plan["minecraft"])
        require(core is not None, f"Publish Core {plan['core_version']} for Minecraft {plan['minecraft']} first. This companion workflow never publishes or updates Core.")
        require(any(f.get("primary") for f in core.get("files", [])), "The pinned Core release has no primary runtime file.")
        result.append({"project_id": CORE_PROJECT, "version_id": core["id"], "dependency_type": "required"})
    return result


def payload(plan, project_id, deps):
    return {"project_id": project_id, "name": f"{plan['title']} {plan['version']} - Minecraft {plan['minecraft']}",
            "version_number": plan["version"], "game_versions": [plan["minecraft"]], "loaders": ["fabric"],
            "version_type": plan["channel"], "environment": "client_and_server", "featured": False,
            "changelog": plan["changelog"], "dependencies": deps,
            "file_parts": ["mod", "sources"], "primary_file": "mod", "file_types": {"sources": "sources-jar"}}


def dependency_key(items):
    return sorted((d.get("project_id"), d.get("version_id") or "", d.get("dependency_type")) for d in items)


def verify_remote(remote, data, plan):
    for key in ("project_id", "version_number", "game_versions", "loaders", "version_type", "environment"):
        require(remote.get(key) == data[key], "Existing/uploaded release metadata differs; no version was overwritten.")
    require(dependency_key(remote.get("dependencies", [])) == dependency_key(data["dependencies"]),
            "Existing/uploaded release dependencies differ, including its exact Core version ID.")
    actual = remote.get("files", [])
    require(len(actual) == len(plan["files"]), "Existing/uploaded release has a different file set.")
    for local in plan["files"]:
        matches = [f for f in actual if f.get("filename") == local["name"]]
        require(len(matches) == 1, "Existing/uploaded release has different artifact filenames.")
        f = matches[0]
        require(f.get("hashes", {}).get("sha512") == local["hashes"]["sha512"] and f.get("size") == local["bytes"],
                "Existing/uploaded artifact hash differs. Bump the mod version for changed artifacts; never replace a published version.")
        require(f.get("primary") == (local["kind"] == "mod"), "The primary download must be the runtime jar.")
        if local["kind"] == "sources":
            require(f.get("file_type") == "sources-jar", "The source attachment has the wrong file type.")
    # Names/changelogs are intentionally not overwritten or compared: preserve owner edits on Modrinth.


def publish_all(api, plans, sleep=time.sleep):
    require(bool(api.token), "Set the MODRINTH_TOKEN repository secret before publishing.")
    require(len(plans) == len(TARGETS) and {p["minecraft"] for p in plans} == set(TARGETS),
            "Both Minecraft builds must pass before publishing either target.")
    require(len({(p["repository"], p["version"], p["project"], p["source_sha"], p["channel"]) for p in plans}) == 1,
            "Target artifacts do not belong to one coherent repository release.")
    target = project(api, plans[0]["project"])
    expected_id, expected_slug = PROJECTS[plans[0]["repository"]][2:]
    require(target["id"] == expected_id if expected_id else target["slug"] == expected_slug,
            "Resolved Modrinth project does not belong to this repository; no cross-project release is allowed.")
    voice = project(api, "simple-voice-chat")
    prepared = []
    # Preflight every target and dependency before the first non-transactional upload.
    for plan in sorted(plans, key=lambda p: p["minecraft"]):
        data = payload(plan, target["id"], dependencies(api, plan, voice["id"]))
        existing = slot(api, target["id"], plan["version"], plan["minecraft"])
        if existing:
            verify_remote(existing, data, plan)
        prepared.append((plan, data, existing))
    receipts = []
    for plan, data, existing in prepared:
        reused = existing is not None
        if not existing:
            files = {f["kind"]: plan["directory"] / f["name"] for f in plan["files"]}
            try:
                created = api.create(data, files)
                identifier(created.get("id"))
                existing = api.request("GET", "/version/" + identifier(created["id"]))
            except UncertainUpload:
                for delay in (1, 3, 5):
                    sleep(delay)
                    existing = slot(api, target["id"], plan["version"], plan["minecraft"])
                    if existing:
                        break
                require(existing is not None, "Upload outcome remains uncertain. Re-run the workflow after checking Modrinth; the uploader will reconcile completed versions instead of blindly posting again.")
        verify_remote(existing, data, plan)
        receipts.append({"minecraft": plan["minecraft"], "version": plan["version"], "id": existing["id"],
                         "url": f"https://modrinth.com/mod/{target['slug']}/version/{existing['id']}",
                         "reused": reused, "files": plan["files"], "dependencies": data["dependencies"]})
    return receipts

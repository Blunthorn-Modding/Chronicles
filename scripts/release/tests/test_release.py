import copy
import hashlib
import io
import json
import subprocess
import sys
import tempfile
import unittest
import urllib.error
import zipfile
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from modrinth import Api, NoRedirect, UncertainUpload, publish_all
from release_lib import CORE_PROJECT, CORE_REPOSITORY, PROJECTS, TARGETS, ReleaseError
from release_lib import configuration, context, load_plan, make_plan, notes, verify_core

REPO = "Blunthorn-Modding/Chronicles-The-Quite-Below"


class Workspace:
    def __init__(self, root, repository=REPO):
        self.root, self.repository = Path(root), repository
        self.mod, self.title, self.project, self.slug = PROJECTS[repository]
        self.version = "0.4.2" if repository == CORE_REPOSITORY else "0.2.3"
        self.core = "" if repository == CORE_REPOSITORY else "0.4.2"
        (self.root / ".github").mkdir()
        config = {"schema": 1, "repository": repository, "project": self.project or self.slug,
                  "core_source_ref": "a" * 40 if self.core else None,
                  "changelog": "docs/releases/{version}/CHANGELOG.md"}
        (self.root / ".github/modrinth-release.json").write_text(json.dumps(config))
        props = "mod_version=" + self.version
        if self.core:
            props += "\ncore_version=0.4.2\ncore_dependency==0.4.2"
        (self.root / "gradle.properties").write_text(props)
        self.changelog = self.root / "docs/releases" / self.version / "CHANGELOG.md"
        self.changelog.parent.mkdir(parents=True)
        self.changelog.write_text("- Select Source city through the Region subtype picker.\n")
        for mc in TARGETS:
            target = self.root / "versions" / mc
            target.mkdir(parents=True)
            (target / "gradle.properties").write_text("minecraft_version=" + mc)
        self.git("init", "-b", "main")
        self.git("config", "user.name", "Release fixture")
        self.git("config", "user.email", "release@example.invalid")
        self.git("add", ".")
        self.git("commit", "-m", "Release fixture")
        self.sha = self.git("rev-parse", "HEAD")
        self.git("update-ref", "refs/remotes/origin/main", self.sha)
        self.git("tag", "v" + self.version)

    def git(self, *args):
        result = subprocess.run(["git", "-c", "safe.directory=" + self.root.resolve().as_posix(), "-C", str(self.root), *args],
                                capture_output=True, text=True, timeout=30)
        if result.returncode:
            raise RuntimeError(result.stderr)
        return result.stdout.strip()

    def build(self, mc, metadata_mc=None):
        directory = self.root / "versions" / mc / "build/libs"
        directory.mkdir(parents=True)
        filename = f"{self.mod}-mc{mc}-{self.version}.jar"
        depends = {"minecraft": metadata_mc or mc}
        if self.core:
            depends["chronicle_core"] = "=" + self.core
        with zipfile.ZipFile(directory / filename, "w") as jar:
            jar.writestr("fabric.mod.json", json.dumps({"id": self.mod, "version": self.version, "depends": depends}))
            jar.writestr("example.class", b"fixture")
        with zipfile.ZipFile(directory / filename.replace(".jar", "-sources.jar"), "w") as jar:
            jar.writestr("example.java", "// fixture")
        results = self.root / "versions" / mc / "build/test-results/test"
        results.mkdir(parents=True)
        (results / "TEST-fixture.xml").write_text('<testsuite tests="3" failures="0" errors="0" skipped="0"/>')

    def plans(self):
        result = []
        for mc in TARGETS:
            self.build(mc)
            output = self.root / "plans" / mc
            make_plan(self.root, self.repository, self.sha, mc, "beta", output)
            result.append(load_plan(output / "plan.json", self.repository, self.sha, self.version, self.core, self.project or self.slug))
        return result


class FakeApi:
    token = "fixture-owner-token"

    def __init__(self, plans):
        self.target = {"id": "TARGET01", "slug": plans[0]["project"] if plans[0]["project"] == "chronicle-journey" else "the-quiet-below", "status": "approved"}
        if plans[0]["mod"] == "chronicle_core":
            self.target.update(id=CORE_PROJECT, slug="chronicles")
        elif plans[0]["project"] != "chronicle-journey":
            self.target["id"] = plans[0]["project"]
        self.projects = {plans[0]["project"]: self.target, "simple-voice-chat": {"id": "VOICE001", "slug": "simple-voice-chat", "status": "approved"}}
        self.stored = {self.target["id"]: []}
        if plans[0]["mod"] != "chronicle_core":
            self.stored[CORE_PROJECT] = [{"id": "CORE" + mc.replace(".", ""), "project_id": CORE_PROJECT,
                                          "version_number": plans[0]["core_version"], "game_versions": [mc], "loaders": ["fabric"],
                                          "status": "listed", "files": [{"primary": True}]} for mc in TARGETS]
        self.created, self.calls = [], []
        self.uncertain = False

    def request(self, method, path, *args):
        self.calls.append((method, path))
        if path.startswith("/version/"):
            return copy.deepcopy(next(v for values in self.stored.values() for v in values if v["id"] == path.split("/")[-1]))
        key = path.split("/")[2]
        if "/version?" in path:
            return copy.deepcopy(self.stored.get(key, []))
        return copy.deepcopy(self.projects[key])

    def create(self, data, files):
        # A companion can only write its own project, not Core or another companion.
        if data["project_id"] != self.target["id"]:
            raise AssertionError("Cross-project publication")
        self.created.append(copy.deepcopy(data))
        result = {**copy.deepcopy(data), "id": "NEW" + str(len(self.created)), "status": "listed", "files": []}
        for kind, file in files.items():
            result["files"].append({"filename": file.name, "size": file.stat().st_size, "primary": kind == "mod",
                                    "file_type": "sources-jar" if kind == "sources" else None,
                                    "hashes": {"sha512": hashlib.sha512(file.read_bytes()).hexdigest()}})
        self.stored.setdefault(data["project_id"], []).append(result)
        if self.uncertain:
            raise UncertainUpload("Lost response after successful creation")
        return copy.deepcopy(result)


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.workspace = Workspace(self.tmp.name)

    def test_companion_release_retains_its_core_pin_and_own_version(self):
        result = configuration(self.workspace.root, REPO)
        self.assertEqual("0.2.3", result["version"])
        self.assertEqual("0.4.2", result["core_version"])
        self.assertEqual("a" * 40, result["core_source_ref"])
        plans = self.workspace.plans()
        api = FakeApi(plans)
        receipts = publish_all(api, plans)
        self.assertEqual(2, len(api.created))
        self.assertTrue(all(v["project_id"] == PROJECTS[REPO][2] for v in api.created))
        for receipt in receipts:
            core = next(d for d in receipt["dependencies"] if d["project_id"] == CORE_PROJECT)
            self.assertEqual("CORE" + receipt["minecraft"].replace(".", ""), core["version_id"])
        self.assertEqual("0.4.2", configuration(self.workspace.root, REPO)["core_version"])

    def test_missing_second_core_target_prevents_both_uploads(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        api.stored[CORE_PROJECT] = api.stored[CORE_PROJECT][:1]
        with self.assertRaisesRegex(ReleaseError, "Publish Core"):
            publish_all(api, plans)
        self.assertEqual([], api.created)

    def test_both_builds_are_required_before_any_network_call(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        with self.assertRaisesRegex(ReleaseError, "Both Minecraft"):
            publish_all(api, plans[:1])
        self.assertEqual([], api.calls)

    def test_missing_publish_token_does_not_affect_plan_generation_or_write_anything(self):
        plans = self.workspace.plans(); api = FakeApi(plans); api.token = ""
        self.assertEqual(2, len(plans))
        with self.assertRaisesRegex(ReleaseError, "MODRINTH_TOKEN"):
            publish_all(api, plans)
        self.assertEqual([], api.calls)

    def test_both_remote_slots_are_checked_before_first_new_upload(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        publish_all(api, plans)
        # Leave only a conflicting second target: the missing first target must not be posted.
        api.stored[api.target["id"]] = api.stored[api.target["id"]][1:]
        api.stored[api.target["id"]][0]["files"][0]["hashes"]["sha512"] = "conflict"
        api.created.clear()
        with self.assertRaises(ReleaseError):
            publish_all(api, plans)
        self.assertEqual([], api.created)

    def test_rerun_reuses_matching_files_and_preserves_owner_edited_notes(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        publish_all(api, plans)
        for version in api.stored[api.target["id"]]:
            version["name"] = "Owner's release title"
            version["changelog"] = "Owner's shorter release notes"
        receipts = publish_all(api, plans)
        self.assertEqual(2, len(api.created))
        self.assertTrue(all(r["reused"] for r in receipts))
        self.assertTrue(all(v["changelog"] == "Owner's shorter release notes" for v in api.stored[api.target["id"]]))

    def test_hash_conflict_is_never_replaced_or_deleted(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        publish_all(api, plans)
        api.stored[api.target["id"]][1]["files"][0]["hashes"]["sha512"] = "changed"
        with self.assertRaisesRegex(ReleaseError, "hash differs"):
            publish_all(api, plans)
        self.assertEqual(2, len(api.created))
        self.assertTrue(all(method == "GET" for method, _ in api.calls))

    def test_ambiguous_dependency_never_chooses_latest(self):
        plans = self.workspace.plans(); api = FakeApi(plans)
        api.stored[CORE_PROJECT].append(copy.deepcopy(api.stored[CORE_PROJECT][0]))
        with self.assertRaisesRegex(ReleaseError, "Ambiguous"):
            publish_all(api, plans)
        self.assertEqual([], api.created)

    def test_uncertain_upload_is_reconciled_without_duplicate_post(self):
        plans = self.workspace.plans(); api = FakeApi(plans); api.uncertain = True
        receipts = publish_all(api, plans, sleep=lambda _: None)
        self.assertEqual(2, len(receipts))
        self.assertEqual(2, len(api.created))

    def test_mutated_local_artifact_is_rejected(self):
        plans = self.workspace.plans()
        path = plans[0]["directory"]
        (path / plans[0]["files"][0]["name"]).write_bytes(b"changed")
        with self.assertRaisesRegex(ReleaseError, "hash/size changed"):
            load_plan(path / "plan.json", REPO, self.workspace.sha, self.workspace.version, self.workspace.core, self.workspace.project)

    def test_plan_cannot_be_substituted_from_another_source_commit(self):
        plans = self.workspace.plans(); path = plans[0]["directory"] / "plan.json"
        with self.assertRaisesRegex(ReleaseError, "preflight source"):
            load_plan(path, REPO, "b" * 40, self.workspace.version, self.workspace.core, self.workspace.project)

    def test_uncommitted_notes_are_not_packaged_as_committed_release_notes(self):
        self.workspace.build("1.21.1")
        self.workspace.changelog.write_text("- Another legitimate change.\n")
        with self.assertRaises(ReleaseError):
            make_plan(self.workspace.root, REPO, self.workspace.sha, "1.21.1", "beta", self.workspace.root / "plan")

    def test_range_pin_and_cross_project_override_are_rejected(self):
        with self.assertRaisesRegex(ReleaseError, "configured Modrinth"):
            configuration(self.workspace.root, REPO, CORE_PROJECT)
        props = self.workspace.root / "gradle.properties"
        props.write_text(props.read_text().replace("core_dependency==", "core_dependency=>="))
        with self.assertRaisesRegex(ReleaseError, "exact matching"):
            configuration(self.workspace.root, REPO)

    def test_uploaded_bytes_are_verified_without_replacing_a_bad_upload(self):
        plans = self.workspace.plans(); api = FakeApi(plans); create = api.create
        def damaged(data, files):
            result = create(data, files)
            api.stored[api.target["id"]][-1]["files"][0]["hashes"]["sha512"] = "damaged"
            return result
        api.create = damaged
        with self.assertRaisesRegex(ReleaseError, "hash differs"):
            publish_all(api, plans)
        self.assertEqual(1, len(api.created))

    def test_wrong_minecraft_jar_is_rejected_before_publication(self):
        self.workspace.build("1.21.1", metadata_mc="1.21.10")
        with self.assertRaisesRegex(ReleaseError, "another Minecraft"):
            make_plan(self.workspace.root, REPO, self.workspace.sha, "1.21.1", "beta", self.workspace.root / "plan")

    def test_publication_requires_matching_tag_and_main_ancestry(self):
        with self.assertRaisesRegex(ReleaseError, "matching v"):
            context(self.workspace.root, REPO, "main", publishing=True)
        self.assertEqual(self.workspace.sha, context(self.workspace.root, REPO, "v0.2.3", publishing=True)["source_sha"])
        self.workspace.git("update-ref", "-d", "refs/remotes/origin/main")
        with self.assertRaises(ReleaseError):
            context(self.workspace.root, REPO, "v0.2.3", publishing=True)

    def test_core_source_version_is_verified_independently_of_automation(self):
        verify_core(self.workspace.root, "0.2.3", self.workspace.sha)
        with self.assertRaisesRegex(ReleaseError, "wrong version"):
            verify_core(self.workspace.root, "0.4.2", self.workspace.sha)

    def test_private_pending_journey_does_not_need_public_discovery_to_build(self):
        with tempfile.TemporaryDirectory() as root:
            workspace = Workspace(root, "Blunthorn-Modding/Chronicles-Journey")
            plans = workspace.plans(); api = FakeApi(plans)
            api.target["status"] = "processing"
            self.assertEqual("chronicle-journey", plans[0]["project"])
            with self.assertRaisesRegex(ReleaseError, "awaiting moderation"):
                publish_all(api, plans)
            self.assertEqual([], api.created)

    def test_journey_project_override_cannot_publish_into_core(self):
        with tempfile.TemporaryDirectory() as root:
            workspace = Workspace(root, "Blunthorn-Modding/Chronicles-Journey")
            plans = workspace.plans(); api = FakeApi(plans)
            api.target.update(id=CORE_PROJECT, slug="chronicles")
            # Even an owner token with access to both projects cannot use the wrong destination.
            for plan in plans:
                plan["project"] = CORE_PROJECT
            api.projects[CORE_PROJECT] = api.target
            with self.assertRaisesRegex(ReleaseError, "cross-project"):
                publish_all(api, plans)
            self.assertEqual([], api.created)

    def test_core_release_has_no_companion_or_core_dependency_upload(self):
        with tempfile.TemporaryDirectory() as root:
            workspace = Workspace(root, CORE_REPOSITORY)
            plans = workspace.plans(); api = FakeApi(plans)
            receipts = publish_all(api, plans)
            self.assertTrue(all(v["project_id"] == CORE_PROJECT for v in api.created))
            self.assertTrue(all(CORE_PROJECT not in [d["project_id"] for d in r["dependencies"]] for r in receipts))

    def test_owner_style_notes_and_gameplay_ai_are_allowed_internal_prose_is_rejected(self):
        for text in ("Backport ecology, sculk effects, stations, and client visuals to Fabric 1.21.1.",
                     "- Requires Chronicle Core 0.4.2.", "- Fix villager AI getting stuck at doors."):
            self.assertTrue(notes(text))
        for text in ("2,453 tests passed.", "AI-assisted development changes.", "See reports/review/ for verification evidence.", "Merged PR #10."):
            with self.assertRaises(ReleaseError):
                notes(text)

    def test_minecraft_specific_notes_keep_a_backport_short(self):
        config_path = self.workspace.root / ".github/modrinth-release.json"
        config = json.loads(config_path.read_text())
        config["changelog"] = "docs/releases/{version}/mc-{minecraft}/CHANGELOG.md"
        config_path.write_text(json.dumps(config))
        expected = {"1.21.1": "Backport station and ecology fixes to Fabric 1.21.1.\n",
                    "1.21.10": "- Add source Region selection in the editor.\n"}
        for mc, text in expected.items():
            path = self.workspace.changelog.parent / ("mc-" + mc) / "CHANGELOG.md"
            path.parent.mkdir(); path.write_text(text)
        self.workspace.git("add", "."); self.workspace.git("commit", "-m", "Target-specific public notes")
        self.workspace.sha = self.workspace.git("rev-parse", "HEAD")
        plans = self.workspace.plans()
        self.assertEqual(expected, {p["minecraft"]: p["changelog"] for p in plans})
        with self.assertRaisesRegex(ReleaseError, "relative-link wrapper"):
            notes("See the [shared changelog](../CHANGELOG.md).")


class ApiTests(unittest.TestCase):
    def test_get_retries_rate_limit_with_bounded_wait(self):
        waits = []; api = Api("never-log-this-token", sleep=waits.append)
        response = io.BytesIO(b'{"ok": true}')
        opener = unittest.mock.Mock()
        opener.open.side_effect = [urllib.error.HTTPError("https://api.modrinth.com", 429, "wait", {"Retry-After": "999"}, None), response]
        api.opener = opener
        self.assertEqual({"ok": True}, api.request("GET", "/project/test"))
        self.assertEqual([30], waits)

    def test_post_transport_failure_is_not_blindly_retried_or_logged(self):
        api = Api("never-log-this-token", sleep=lambda _: self.fail("POST retried"))
        api.opener = unittest.mock.Mock()
        api.opener.open.side_effect = urllib.error.URLError("never-log-this-token")
        with self.assertRaises(UncertainUpload) as caught:
            api.request("POST", "/version", b"fixture")
        self.assertNotIn("never-log-this-token", str(caught.exception))
        self.assertEqual(1, api.opener.open.call_count)

    def test_authenticated_redirect_is_refused(self):
        with self.assertRaisesRegex(ReleaseError, "not forwarded"):
            NoRedirect().redirect_request(None, None, 302, "redirect", {}, "https://example.invalid")


if __name__ == "__main__":
    unittest.main()

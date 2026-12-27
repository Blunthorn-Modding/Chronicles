"""Entry points used by the independent release workflows (Python standard library only)."""
from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

from modrinth import Api, publish_all
from release_lib import ReleaseError, TARGETS, configuration, context, load_plan, make_plan, require, verify_core


def boolean(value):
    if value not in ("true", "false"):
        raise argparse.ArgumentTypeError("Expected true or false.")
    return value == "true"


def output(values):
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as stream:
            for key, value in values.items():
                text = str(value or "")
                require("\n" not in text and "\r" not in text, "Invalid workflow output.")
                stream.write(f"{key}={text}\n")


def summary(text):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as stream:
            stream.write(text + "\n")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("context", "plan", "notes-check"):
        command = sub.add_parser(name)
        command.add_argument("--root", type=Path, required=True)
        command.add_argument("--repository", required=True)
        command.add_argument("--project", default="")
        if name == "context":
            command.add_argument("--ref", required=True)
            command.add_argument("--publish", type=boolean, default=False)
        if name == "plan":
            command.add_argument("--source-sha", required=True)
            command.add_argument("--minecraft", choices=TARGETS, required=True)
            command.add_argument("--channel", choices=("alpha", "beta", "release"), required=True)
            command.add_argument("--output", type=Path, required=True)
    command = sub.add_parser("verify-core")
    command.add_argument("--root", type=Path, required=True)
    command.add_argument("--version", required=True)
    command.add_argument("--ref", required=True)
    command = sub.add_parser("publish")
    command.add_argument("--artifacts", type=Path, required=True)
    command.add_argument("--repository", required=True)
    command.add_argument("--source-sha", required=True)
    command.add_argument("--version", required=True)
    command.add_argument("--core-version", default="")
    command.add_argument("--project", required=True)
    command.add_argument("--channel", choices=("alpha", "beta", "release"), required=True)
    command.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(argv)
    if args.command == "context":
        result = context(args.root, args.repository, args.ref, args.publish, args.project)
        values = {key: result[key] for key in ("source_sha", "mod", "version", "project", "core_version", "core_source_ref")}
        output({**values, "minecraft": json.dumps(TARGETS)})
        print(f"Validated {args.repository} {result['version']}; publish={args.publish}.")
        if result["core_version"]:
            print(f"Compile against pinned Core {result['core_version']} at {result['core_source_ref']}; do not publish Core.")
    elif args.command == "verify-core":
        verify_core(args.root, args.version, args.ref)
        print("Pinned Core source identity and version match.")
    elif args.command == "notes-check":
        configuration(args.root, args.repository, args.project)
        print("Version notes and release configuration pass.")
    elif args.command == "plan":
        result = make_plan(args.root, args.repository, args.source_sha, args.minecraft, args.channel, args.output, args.project)
        print(f"Prepared {result['mod']} {result['version']} for Minecraft {args.minecraft}; no upload performed.")
        summary(f"### {result['mod']} / Minecraft {args.minecraft}\n\nBuilt and tested version **{result['version']}**. "
                f"Java tests: {result['tests']['tests'] - result['tests']['skipped']} passed, {result['tests']['skipped']} skipped. "
                "Runtime jar, source jar, hashes and publication plan are workflow artifacts.")
    elif args.command == "publish":
        paths = sorted(args.artifacts.glob("**/plan.json"))
        plans = [load_plan(path, args.repository, args.source_sha, args.version, args.core_version, args.project) for path in paths]
        require(all(p["channel"] == args.channel for p in plans), "Artifact release channel differs from the requested channel.")
        receipts = publish_all(Api(os.environ.get("MODRINTH_TOKEN", "")), plans)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps({"repository": args.repository, "source_sha": args.source_sha, "versions": receipts}, indent=2) + "\n", encoding="utf-8")
        for result in receipts:
            print(f"{'Reused' if result['reused'] else 'Published'} Minecraft {result['minecraft']}: {result['url']}")
            summary(f"- Minecraft {result['minecraft']}: [{result['version']}]({result['url']}) "
                    f"({'existing matching upload' if result['reused'] else 'uploaded and hash-verified'}).")


if __name__ == "__main__":
    try:
        main()
    except (ReleaseError, ValueError, OSError, KeyError) as error:
        # Exception messages never include requests, token values, or authenticated headers.
        message = str(error)
        token = os.environ.get("MODRINTH_TOKEN", "")
        if token:
            message = message.replace(token, "[redacted]")
        print("Release stopped: " + message[:1000], file=sys.stderr)
        sys.exit(1)

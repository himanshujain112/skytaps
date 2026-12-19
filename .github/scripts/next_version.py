"""Plan a stable tag without changing any refs. Read reserved release names on stdin."""

import os
import re
import subprocess
import sys


STABLE = re.compile(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")


def next_tag(bump, tags, at_head, releases):
    if bump not in ("patch", "minor", "major"):
        raise ValueError("Choose patch, minor or major.")
    existing = {tag for tag in at_head if STABLE.fullmatch(tag)}
    if existing & set(releases):
        raise ValueError("This commit already has a release or draft. Check GitHub Releases.")

    # A tag without a release on this commit can be an interrupted dispatch.
    # Calculate the original bump again so a retry cannot skip a version.
    reserved = (set(tags) | set(releases)) - existing
    versions = [
        tuple(map(int, match.groups()))
        for tag in reserved
        if (match := STABLE.fullmatch(tag))
    ]
    major, minor, patch = max(versions, default=(0, 0, 0))
    candidate = {
        "patch": f"v{major}.{minor}.{patch + 1}",
        "minor": f"v{major}.{minor + 1}.0",
        "major": f"v{major + 1}.0.0",
    }[bump]
    if existing and existing != {candidate}:
        raise ValueError("This commit is already tagged. Retry the original bump or check the tag.")
    return candidate, bool(existing)


def git(*args):
    return subprocess.check_output(["git", *args], text=True).splitlines()


if __name__ == "__main__":
    try:
        tag, reuse = next_tag(
            sys.argv[1],
            git("tag", "--list", "v*"),
            git("tag", "--points-at", "HEAD"),
            sys.stdin.read().splitlines(),
        )
    except ValueError as error:
        sys.exit(f"Release stopped. {error}")
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        print(f"tag={tag}", f"reuse={str(reuse).lower()}", sep="\n", file=output)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print(f"**{tag}** from `{os.environ['GITHUB_SHA']}`", file=summary)

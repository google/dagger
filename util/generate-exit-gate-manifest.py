"""Generates an OSS Exit Gate manifest for staged Dagger Maven artifacts.

Usage:
  python3 util/generate-exit-gate-manifest.py <version> <output_path>
"""

import collections
import json
import subprocess
import sys

_PROJECT = "oss-exit-gate-prod"
_LOCATION = "us"
_REPOSITORY = "dagger--mavencentral"

# Exact set of 22 Maven artifacts published by util/deploy-dagger.sh (15),
# util/deploy-hilt.sh (5), and util/deploy-hilt-gradle-plugin.sh (2). Verifying
# against this set prevents partial or stray manifests from being promoted.
EXPECTED_PACKAGES = {
    "com.google.dagger": (
        "dagger",
        "dagger-android",
        "dagger-android-legacy",
        "dagger-android-processor",
        "dagger-android-support",
        "dagger-android-support-legacy",
        "dagger-compiler",
        "dagger-grpc-server",
        "dagger-grpc-server-annotations",
        "dagger-grpc-server-processor",
        "dagger-gwt",
        "dagger-lint",
        "dagger-lint-aar",
        "dagger-producers",
        "dagger-spi",
        "hilt-android",
        "hilt-android-compiler",
        "hilt-android-gradle-plugin",
        "hilt-android-testing",
        "hilt-compiler",
        "hilt-core",
    ),
    "com.google.dagger.hilt.android": (
        "com.google.dagger.hilt.android.gradle.plugin",
    ),
}


def main(argv):
  if len(argv) != 3 or not argv[1] or not argv[2]:
    raise SystemExit(f"Usage: {argv[0]} <version> <output_path>")

  generate_manifest(argv[1], argv[2])


def generate_manifest(version, output_path):
  """Generates and writes the Exit Gate manifest JSON file for `version`."""
  manifest = _build_manifest(version)

  with open(output_path, "w", encoding="utf-8") as fh:
    fh.write(json.dumps(manifest, indent=2) + "\n")

  # Print a brief summary for the workflow logs (not parsed downstream).
  total = sum(len(group["packages"]) for group in manifest["publishing_groups"])
  namespaces = [group["namespace"] for group in manifest["publishing_groups"]]
  print(
      f"Generated {output_path} with {total} staged packages across"
      f" {namespaces}"
  )


def _build_manifest(version):
  """Validates staged packages and returns the Exit Gate manifest dict."""
  staged = _list_staged_packages(version)
  expected = set()
  for namespace, names in EXPECTED_PACKAGES.items():
    for name in names:
      expected.add((namespace, name))

  missing = sorted(
      f"{namespace}:{name}" for namespace, name in expected - staged
  )
  unexpected = sorted(
      f"{namespace}:{name}" for namespace, name in staged - expected
  )
  if missing or unexpected:
    details = []
    if missing:
      details.append(f"missing ({len(missing)}): {', '.join(missing)}")
    if unexpected:
      details.append(f"unexpected ({len(unexpected)}): {', '.join(unexpected)}")
    raise RuntimeError(
        f"Staged packages for version {version} do not match expected Dagger"
        f" release artifacts; {'; '.join(details)}"
    )

  groups = collections.defaultdict(list)
  for namespace, name in sorted(staged):
    groups[namespace].append({"name": name, "version": version})

  return {
      "publish_all": False,
      "publishing_groups": [
          {"namespace": namespace, "packages": packages}
          for namespace, packages in sorted(groups.items())
      ],
  }


def _list_staged_packages(version):
  """Returns `(namespace, name)` tuples staged for `version`."""
  staged = set()
  for pkg_path in sorted(_list_packages()):
    pkg_id = pkg_path.strip().split("/")[-1]
    if ":" not in pkg_id:
      continue
    if _is_version_staged(pkg_id, version):
      namespace, name = pkg_id.split(":", 1)
      staged.add((namespace, name))
  return staged


def _list_packages():
  """Returns package IDs (or resource paths) in the repository.

  `gcloud artifacts packages list --format=value(name)` outputs bare package
  IDs such as `com.google.dagger:dagger`; `_list_staged_packages` also handles
  full `.../packages/<id>` resource paths.
  """
  return subprocess.check_output(
      [
          "gcloud",
          "artifacts",
          "packages",
          "list",
          f"--project={_PROJECT}",
          f"--location={_LOCATION}",
          f"--repository={_REPOSITORY}",
          "--format=value(name)",
      ],
      text=True,
  ).splitlines()


def _is_version_staged(pkg_id, version):
  """Returns True if `pkg_id@version` is staged; raises on API errors."""
  # Query Artifact Registry for `pkg_id@version`. Capture stderr with
  # check=False so a missing version (NOT_FOUND) returns False while auth,
  # quota, or network failures still raise RuntimeError.
  result = subprocess.run(
      [
          "gcloud",
          "artifacts",
          "versions",
          "describe",
          version,
          f"--package={pkg_id}",
          f"--project={_PROJECT}",
          f"--location={_LOCATION}",
          f"--repository={_REPOSITORY}",
      ],
      stdout=subprocess.DEVNULL,
      stderr=subprocess.PIPE,
      text=True,
      check=False,
  )
  if result.returncode == 0:
    return True
  stderr = result.stderr.strip()
  if "NOT_FOUND" in stderr or "not found" in stderr.lower():
    return False
  raise RuntimeError(
      f"Failed to check staged version {version} for {pkg_id} (exit"
      f" {result.returncode}): {stderr}"
  )


if __name__ == "__main__":
  main(sys.argv)

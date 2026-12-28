#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage: scripts/download-android-app.sh <project-dir>

Downloads APK assets from the latest GitHub release into the specified project.
Set GITHUB_REPOSITORY=owner/repository when it cannot be inferred from Git.
Set ANDROID_RELEASE_REPOSITORY=owner/repository to override the release source
(defaults to the repo's ANDROID_RELEASE_REPOSITORY variable or <owner>/App-Release-Android).
Requires GitHub CLI (gh); shared releases also require Python 3.
EOF
}

if [[ "${0##*/}" == "download.sh" ]]; then
    PROJECT_DIR="$(cd -- "$(dirname -- "$0")" && pwd)"
    if [[ "$#" -gt 0 ]]; then
        if [[ "$#" -eq 1 && ( "$1" == "-h" || "$1" == "--help" ) ]]; then
            usage
            exit 0
        fi
        usage >&2
        exit 2
    fi
else
    if [[ "$#" -lt 1 || "$1" == "-h" || "$1" == "--help" ]]; then
        usage
        [[ "$#" -ge 1 ]] && exit 0
        exit 2
    fi
    if [[ "$#" -gt 1 ]]; then
        usage >&2
        exit 2
    fi
    PROJECT_DIR="$(cd -- "$1" && pwd)"
fi
REPOSITORY="${GITHUB_REPOSITORY:-}"
if [[ -z "$REPOSITORY" ]]; then
    remote="$(git -C "$PROJECT_DIR" remote get-url origin 2>/dev/null || true)"
    case "$remote" in
        https://github.com/*) REPOSITORY="${remote#https://github.com/}" ;;
        git@github.com:*) REPOSITORY="${remote#git@github.com:}" ;;
        ssh://git@github.com/*) REPOSITORY="${remote#ssh://git@github.com/}" ;;
    esac
    REPOSITORY="${REPOSITORY%.git}"
fi

if [[ ! "$REPOSITORY" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]]; then
    echo "Could not determine GitHub repository. Set GITHUB_REPOSITORY=owner/repository." >&2
    exit 1
fi
if ! command -v gh >/dev/null 2>&1; then
    echo "GitHub CLI (gh) is required to download release assets." >&2
    exit 1
fi

RELEASE_REPOSITORY="${ANDROID_RELEASE_REPOSITORY:-}"
if [[ -z "$RELEASE_REPOSITORY" ]]; then
    RELEASE_REPOSITORY="$(gh variable get ANDROID_RELEASE_REPOSITORY --repo "$REPOSITORY" 2>/dev/null || true)"
fi
if [[ -z "$RELEASE_REPOSITORY" ]]; then
    shared_candidate="${REPOSITORY%%/*}/App-Release-Android"
    if gh repo view "$shared_candidate" >/dev/null 2>&1; then
        RELEASE_REPOSITORY="$shared_candidate"
    else
        RELEASE_REPOSITORY="$REPOSITORY"
    fi
fi
if [[ ! "$RELEASE_REPOSITORY" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]]; then
    echo "Invalid ANDROID_RELEASE_REPOSITORY." >&2
    exit 1
fi
release_tag=""
if [[ "$RELEASE_REPOSITORY" != "$REPOSITORY" ]]; then
    if ! command -v python3 >/dev/null 2>&1; then
        echo "Python 3 is required to select shared release assets." >&2
        exit 1
    fi
    app_name="${REPOSITORY#*/}"
    if ! release_tag="$(gh api --paginate --slurp "repos/$RELEASE_REPOSITORY/releases?per_page=100" | python3 -c '
import json, re, sys
prefix = sys.argv[1] + "/"
candidates = []
for page in json.load(sys.stdin):
    for release in page:
        tag = release.get("tag_name", "")
        match = re.fullmatch(re.escape(prefix) + r"v(\d+)\.(\d+)\.(\d+)", tag)
        if match and not release.get("draft") and not release.get("prerelease") and any(a.get("name", "").lower().endswith(".apk") for a in release.get("assets", [])):
            candidates.append((tuple(map(int, match.groups())), tag))
if candidates:
    print(max(candidates)[1])
' "$app_name")"; then
        echo "Failed to list releases from $RELEASE_REPOSITORY." >&2
        exit 1
    fi
    if [[ -z "$release_tag" ]]; then
        echo "No APK release found for $app_name in $RELEASE_REPOSITORY." >&2
        exit 1
    fi
fi

download_release() {
    if [[ -n "$release_tag" ]]; then
        gh release download "$release_tag" --repo "$RELEASE_REPOSITORY" --pattern '*.apk' --dir "$PROJECT_DIR" --clobber
    else
        gh release download --repo "$RELEASE_REPOSITORY" --pattern '*.apk' --dir "$PROJECT_DIR" --clobber
    fi
}
if ! download_release; then
    echo "Failed to download APK assets from the latest release of $RELEASE_REPOSITORY." >&2
    exit 1
fi

shopt -s nullglob
apk_files=("$PROJECT_DIR"/*.apk)
if [[ "${#apk_files[@]}" -eq 0 ]]; then
    echo "The latest release of $RELEASE_REPOSITORY has no APK assets." >&2
    exit 1
fi
printf 'Downloaded APK assets from %s to %s\n' "$RELEASE_REPOSITORY" "$PROJECT_DIR"

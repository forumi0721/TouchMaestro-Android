#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage: scripts/build-android-app.sh <project-dir> [debug|release|all] [--clean]

Builds Android variants in the specified project directory. Release builds use
the local keystore in ~/.bin/KeyStore or the shell environment.
EOF
}

if [[ "${0##*/}" == "build.sh" ]]; then
    PROJECT_DIR="$(cd -- "$(dirname -- "$0")" && pwd)"
else
    if [[ "$#" -lt 1 || "$1" == "-h" || "$1" == "--help" ]]; then
        usage
        [[ "$#" -ge 1 ]] && exit 0
        exit 2
    fi
    PROJECT_DIR="$(cd -- "$1" && pwd)"
    shift
fi

if [[ ! -x "$PROJECT_DIR/gradlew" ]]; then
    echo "No executable Gradle wrapper found in $PROJECT_DIR" >&2
    exit 1
fi

variant="${1:-all}"
clean=false
if [[ "${2:-}" == "--clean" ]]; then
    clean=true
elif [[ -n "${2:-}" ]]; then
    usage >&2
    exit 2
fi

case "$variant" in
    debug|release|all) ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
esac

KEYSTORE_HOME="${KEYSTORE_HOME:-$HOME/.bin/KeyStore}"
KEYSTORE_FILE="$KEYSTORE_HOME/release-keystore.jks"
PASSWORD_FILE="$KEYSTORE_HOME/release-keystore.jks.pw"
read_password_entry() {
    local label="$1" file="$2" exclude="${3:-}"
    [[ -f "$file" ]] || return 0
    awk -F: -v label="$label" -v exclude="$exclude" '
        tolower($1) ~ label && (exclude == "" || tolower($1) !~ exclude) {
            value = substr($0, index($0, ":") + 1)
            sub(/^[[:space:]]+/, "", value)
            sub(/[[:space:]]+$/, "", value)
            print value
            exit
        }
    ' "$file"
}

KEY_ALIAS="${KEY_ALIAS:-$(read_password_entry alias "$PASSWORD_FILE")}"
KEY_PASSWORD="${KEY_PASSWORD:-$(read_password_entry 'key.*pass|pass.*key' "$PASSWORD_FILE" store)}"
KEY_STORE_PASSWORD="${KEY_STORE_PASSWORD:-$(read_password_entry 'store.*pass|pass.*store' "$PASSWORD_FILE")}"
export KEY_ALIAS KEY_PASSWORD KEY_STORE_PASSWORD

if [[ "$variant" == "release" || "$variant" == "all" ]]; then
    for name in KEY_ALIAS KEY_PASSWORD KEY_STORE_PASSWORD; do
        if [[ -z "${!name:-}" ]]; then
            echo "Missing $name. Set it in the shell environment or $PASSWORD_FILE before building release." >&2
            exit 1
        fi
    done
    if [[ ! -f "$KEYSTORE_FILE" ]]; then
        echo "Missing local keystore: $KEYSTORE_FILE" >&2
        exit 1
    fi
fi

tasks=()
if [[ "$variant" == "debug" || "$variant" == "all" ]]; then
    tasks+=(assembleDebug)
fi
if [[ "$variant" == "release" || "$variant" == "all" ]]; then
    tasks+=(assembleRelease)
fi
if [[ "$clean" == true ]]; then
    "$PROJECT_DIR/gradlew" --no-daemon -p "$PROJECT_DIR" clean
fi

exec "$PROJECT_DIR/gradlew" --no-daemon -p "$PROJECT_DIR" "-PkeystoreFile=$KEYSTORE_FILE" "${tasks[@]}"

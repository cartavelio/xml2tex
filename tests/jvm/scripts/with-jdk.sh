#!/usr/bin/env bash
# Run one explicit command with JDK 17 (reusing JAVA_HOME/PATH JDK 17 when present,
# otherwise bootstrapping the checksum-pinned Linux x64 Temurin JDK 17).
# Usage: with-jdk.sh [--] COMMAND [ARG ...]; no arguments prints the JDK home.
# JDK_CACHE_DIR overrides ~/.local/share/kun-stack/jdks for isolated verification.
# Other repository toolchains are resolved by the repository's Gradle resolver.
set -euo pipefail

is_jdk17_home() {
    local home=${1:-}
    [[ -n "$home" && -x "$home/bin/java" && -x "$home/bin/javac" ]] || return 1
    local ver
    ver=$("$home/bin/javac" -version 2>&1 || true)
    [[ "$ver" =~ ^javac[[:space:]]+17($|[.+-]) ]]
}

find_existing_jdk17() {
    if [[ -n "${JAVA_HOME:-}" ]] && is_jdk17_home "$JAVA_HOME"; then
        printf '%s\n' "$JAVA_HOME"
        return 0
    fi
    if command -v java >/dev/null 2>&1; then
        local home
        home=$(java -XshowSettings:properties -version 2>&1 | awk '!found && /^[[:space:]]*java\.home = / { sub(/^[[:space:]]*java\.home = /, ""); print; found=1 }' || true)
        if is_jdk17_home "$home"; then
            printf '%s\n' "$home"
            return 0
        fi
    fi
    return 1
}

if existing_jdk=$(find_existing_jdk17); then
    [[ ${1:-} != -- ]] || shift
    if [[ $# == 0 ]]; then
        printf '%s\n' "$existing_jdk"
    else
        JAVA_HOME="$existing_jdk" PATH="$existing_jdk/bin:$PATH" exec "$@"
    fi
    exit 0
fi

[[ $(uname -s) == Linux && $(uname -m) == x86_64 ]] || {
    echo 'No JDK 17 found via JAVA_HOME or PATH; automatic bootstrap supports Linux x64 only.' >&2
    exit 1
}
version='jdk-17.0.21.1+2'
sha='0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4'
url='https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz'
cache=${JDK_CACHE_DIR:-$HOME/.local/share/kun-stack/jdks}
mkdir -p "$cache"
cache=$(realpath "$cache")
jdk="$cache/$version"
exec 9>"$cache/.jdk17.lock"
flock 9
if [[ ! -e $jdk ]]; then
    stage=$(mktemp -d "$cache/.jdk17.XXXXXX")
    trap 'rm -rf -- "$stage"' EXIT
    echo "Obtaining checksum-pinned Temurin $version" >&2
    curl --fail --location --silent --show-error --retry 2 --max-time 300 "$url" -o "$stage/jdk.tar.gz"
    printf '%s  %s\n' "$sha" "$stage/jdk.tar.gz" | sha256sum --check >&2
    mkdir "$stage/unpack"
    tar --extract --gzip --file "$stage/jdk.tar.gz" --directory "$stage/unpack" --no-same-owner
    [[ -x $stage/unpack/$version/bin/java && -x $stage/unpack/$version/bin/javac ]] || {
        echo 'Downloaded archive lacks the pinned JDK layout.' >&2; exit 1;
    }
    grep -q '^JAVA_VERSION="17\.' "$stage/unpack/$version/release"
    printf '%s\n' "$sha" > "$stage/unpack/$version/.archive-sha256"
    mv "$stage/unpack/$version" "$jdk"
    rm -rf -- "$stage"
    trap - EXIT
fi
[[ -x $jdk/bin/java && -x $jdk/bin/javac && $(cat "$jdk/.archive-sha256") == "$sha" ]] || {
    echo 'Existing JDK cache is incomplete or has a different receipt; preserve it and investigate.' >&2
    exit 1
}
flock -u 9
exec 9>&-
[[ ${1:-} != -- ]] || shift
if [[ $# == 0 ]]; then
    printf '%s\n' "$jdk"
else
    JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH" exec "$@"
fi

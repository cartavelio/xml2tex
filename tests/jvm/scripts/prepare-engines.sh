#!/usr/bin/env bash
# Deterministically downloads (SHA-256 verified) and builds the pinned maintained
# Cartavelio Saxon-HE 12.10 and XML Calabash 3.0.54 JARs into an external cache.
set -euo pipefail

SCRIPT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
CACHE_DIR="${XML2TEX_ENGINE_CACHE:-${HOME}/.cache/cartavelio-xml2tex/engines}"

SAXON_REV="9e8f8d57bd06f691568c33b7fb76a3c098f23563"
SAXON_SHA256="86fb0bf37e55f1ed878ed3018a68354bf67d63606099655bdc7fb71c0436a3ef"
SAXON_JAR="${CACHE_DIR}/saxon-he-12.10-${SAXON_REV:0:8}.jar"

CALABASH_REV="9e6b96ea4027c6edd8cad6feaba562ef1df731d0"
CALABASH_SHA256="0b971ed8b305386427fa92f2f58e9245d18bcd34f9f79474f54c7c143f93e7e6"
CALABASH_JAR="${CACHE_DIR}/xmlcalabash-3.0.54-${CALABASH_REV:0:8}.jar"

mkdir -p "${CACHE_DIR}"

if [[ -f "${SAXON_JAR}" && -f "${CALABASH_JAR}" ]]; then
  printf 'SAXON_HE_JAR=%s\nXML_CALABASH_JAR=%s\n' "${SAXON_JAR}" "${CALABASH_JAR}"
  exit 0
fi

if command -v flock >/dev/null 2>&1; then
  LOCK_FILE="${CACHE_DIR}/.build.lock"
  exec 9>"${LOCK_FILE}"
  flock 9
fi

if [[ -f "${SAXON_JAR}" && -f "${CALABASH_JAR}" ]]; then
  printf 'SAXON_HE_JAR=%s\nXML_CALABASH_JAR=%s\n' "${SAXON_JAR}" "${CALABASH_JAR}"
  exit 0
fi

WORK_DIR=$(mktemp -d "${TMPDIR:-/tmp}/xml2tex-engines-XXXXXX")
trap 'rm -rf -- "${WORK_DIR}"' EXIT

sha256_file() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

download_and_verify() {
  local url=$1
  local target=$2
  local expected_sha=$3
  curl -fsSL "${url}" -o "${target}"
  local actual_sha
  actual_sha=$(sha256_file "${target}")
  if [[ "${actual_sha}" != "${expected_sha}" ]]; then
    echo "SHA-256 mismatch for ${url}: expected ${expected_sha}, got ${actual_sha}" >&2
    exit 1
  fi
}

write_git_shim() {
  local bin_dir=$1
  local rev=$2
  mkdir -p "${bin_dir}"
  cat >"${bin_dir}/git" <<EOF
#!/usr/bin/env bash
set -euo pipefail
case "\$*" in
  "rev-parse --short HEAD")
    printf '%s\n' "${rev:0:8}"
    ;;
  "rev-parse --abbrev-ref HEAD")
    printf '%s\n' "HEAD"
    ;;
  "rev-parse HEAD")
    printf '%s\n' "${rev}"
    ;;
  *)
    echo "Unexpected git invocation during tarball build: \$*" >&2
    exit 1
    ;;
esac
EOF
  chmod +x "${bin_dir}/git"
}

if [[ ! -f "${SAXON_JAR}" ]]; then
  download_and_verify \
    "https://codeload.github.com/cartavelio/saxonmirrorhe/tar.gz/${SAXON_REV}" \
    "${WORK_DIR}/saxonmirrorhe.tar.gz" \
    "${SAXON_SHA256}"
  tar -xzf "${WORK_DIR}/saxonmirrorhe.tar.gz" -C "${WORK_DIR}"
  write_git_shim "${WORK_DIR}/saxon-bin" "${SAXON_REV}"
  cat >"${WORK_DIR}/saxon-bin/dotnet" <<'EOF'
#!/usr/bin/env bash
exit 1
EOF
  chmod +x "${WORK_DIR}/saxon-bin/dotnet"
  (
    cd "${WORK_DIR}/saxonmirrorhe-${SAXON_REV}"
    PATH="${WORK_DIR}/saxon-bin:${PATH}" "${SCRIPT_DIR}/with-jdk.sh" -- \
      ./gradlew --no-daemon --configure-on-demand --console=plain :java:he:editionDownloadJar
  )
  cp "${WORK_DIR}/saxonmirrorhe-${SAXON_REV}/java/he/build/libs/download/saxon-he-12.10.jar" "${SAXON_JAR}.tmp"
  mv -f "${SAXON_JAR}.tmp" "${SAXON_JAR}"
fi

if [[ ! -f "${CALABASH_JAR}" ]]; then
  download_and_verify \
    "https://codeload.github.com/cartavelio/xmlcalabash3/tar.gz/${CALABASH_REV}" \
    "${WORK_DIR}/xmlcalabash3.tar.gz" \
    "${CALABASH_SHA256}"
  tar -xzf "${WORK_DIR}/xmlcalabash3.tar.gz" -C "${WORK_DIR}"
  write_git_shim "${WORK_DIR}/calabash-bin" "${CALABASH_REV}"
  (
    cd "${WORK_DIR}/xmlcalabash3-${CALABASH_REV}"
    PATH="${WORK_DIR}/calabash-bin:${PATH}" "${SCRIPT_DIR}/with-jdk.sh" -- \
      ./gradlew --no-daemon --console=plain :xmlcalabash:jar
  )
  cp "${WORK_DIR}/xmlcalabash3-${CALABASH_REV}/xmlcalabash/build/libs/xmlcalabash-3.0.54.jar" "${CALABASH_JAR}.tmp"
  mv -f "${CALABASH_JAR}.tmp" "${CALABASH_JAR}"
fi

printf 'SAXON_HE_JAR=%s\nXML_CALABASH_JAR=%s\n' "${SAXON_JAR}" "${CALABASH_JAR}"

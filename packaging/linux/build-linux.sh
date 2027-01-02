#!/usr/bin/env bash
set -euo pipefail

# Universal x86_64 Linux build of PixelGram Desktop inside official tdesktop centos_env Docker.
# Runs inside WSL2 distro 'PGLinuxBuild' (VHDX on E:\PGLinux\wsl-root\), keeping C: and G:\TBuild\tdesktop\out untouched.

REPO_ROOT="/mnt/c/Users/anglezz/.codex/worktrees/pixelgram-monorepo/PixelGram"
SRC_WIN="/mnt/g/TBuild/tdesktop"
WIN_CACHE="${SRC_WIN}/out/CMakeCache.txt"
SRC_LINUX="/pg-linux/src"
OUT_LINUX="/pg-linux/out"
CCACHE_LINUX="/pg-linux/ccache"
RELEASE_OUT="/mnt/e/PGLinux/release"
VERSION="${1:-13.5.30}"
JOBS="${JOBS:-$(nproc)}"

if ! docker info >/dev/null 2>&1; then
  nohup dockerd >/pg-linux/dockerd.log 2>&1 &
  for i in $(seq 1 30); do
    if docker info >/dev/null 2>&1; then break; fi
    sleep 1
  done
fi

if [ ! -f "${WIN_CACHE}" ]; then
  echo "Error: ${WIN_CACHE} not found (needed to read TDESKTOP_API_ID / TDESKTOP_API_HASH)." >&2
  exit 1
fi

API_ID="$(grep -m1 '^TDESKTOP_API_ID:STRING=' "${WIN_CACHE}" | cut -d= -f2-)"
API_HASH="$(grep -m1 '^TDESKTOP_API_HASH:STRING=' "${WIN_CACHE}" | cut -d= -f2-)"
if [ -z "${API_ID}" ] || [ -z "${API_HASH}" ]; then
  echo "Error: Failed to extract TDESKTOP_API_ID / TDESKTOP_API_HASH from Windows CMakeCache.txt" >&2
  exit 1
fi

echo "==> Syncing tdesktop source tree to native ext4 (${SRC_LINUX})..."
mkdir -p "${SRC_LINUX}" "${OUT_LINUX}" "${CCACHE_LINUX}" "${RELEASE_OUT}"
if [ "${SKIP_RSYNC:-0}" != "1" ]; then
  rsync -a --delete \
    --exclude='.git' \
    --exclude='/out' \
    --exclude='/out/' \
    --exclude='/.vs' \
    --exclude='*.pdb' \
    --exclude='*.obj' \
    "${SRC_WIN}/" "${SRC_LINUX}/"
fi

# Restore git POSIX symlinks that Windows git checked out as 1-line target path text files
python3 - "${SRC_LINUX}" <<'PY'
import os, sys
root = sys.argv[1]
fixed = 0
for dirpath, dirnames, filenames in os.walk(root):
    if '/.git' in dirpath or dirpath.endswith('/.git'):
        continue
    for fn in filenames:
        fp = os.path.join(dirpath, fn)
        if os.path.islink(fp):
            continue
        try:
            st = os.lstat(fp)
            if st.st_size == 0 or st.st_size > 260:
                continue
            raw = open(fp, 'rb').read()
            if b'\x00' in raw or raw.count(b'\n') > 1:
                continue
            target = raw.decode('utf-8').strip()
            if not target or ' ' in target or '\t' in target:
                continue
            if not (target.startswith('.') or '/' in target):
                continue
            resolved = os.path.normpath(os.path.join(dirpath, target))
            if os.path.exists(resolved) and resolved != fp:
                os.unlink(fp)
                os.symlink(target, fp)
                fixed += 1
        except Exception:
            pass
print(f"==> Restored {fixed} POSIX symlinks from Windows checkout.")
PY

# Normalize line endings on shell, python, zxcvbn dicts & cppgir ignore data files so Linux tools never choke on CRLF
find "${SRC_LINUX}/Telegram/build" "${SRC_LINUX}/Telegram" -maxdepth 2 -type f \( -name '*.sh' -o -name '*.py' \) -exec sed -i 's/\r$//' {} +
find "${SRC_LINUX}/cmake/external/glib/cppgir/data" -type f -name '*.ignore' -exec sed -i 's/\r$//' {} +
find "${SRC_LINUX}/Telegram/ThirdParty/zxcvbn" -type f -name '*.txt' -exec sed -i 's/\r$//' {} +

# Sync tgcalls to the exact upstream tdesktop commit matching centos_env:latest's tg_owt (WebRTC M137+ namespace)
TGCALLS_PIN="158c681c951da537e5cfe482a247e4a239fb9026"
TGCALLS_CACHE="/pg-linux/tgcalls-upstream"
if [ ! -f "${TGCALLS_CACHE}/.pin_${TGCALLS_PIN}" ]; then
  echo "==> Fetching upstream tgcalls @ ${TGCALLS_PIN} (matches centos_env:latest tg_owt)..."
  rm -rf "${TGCALLS_CACHE}"
  git init "${TGCALLS_CACHE}"
  git -C "${TGCALLS_CACHE}" remote add origin https://github.com/TelegramMessenger/tgcalls.git
  git -C "${TGCALLS_CACHE}" fetch --depth=1 origin "${TGCALLS_PIN}"
  git -C "${TGCALLS_CACHE}" reset --hard FETCH_HEAD
  curl -fsSL "https://raw.githubusercontent.com/telegramdesktop/tdesktop/dev/Telegram/cmake/lib_tgcalls.cmake" -o "${TGCALLS_CACHE}/.lib_tgcalls.cmake"
  touch "${TGCALLS_CACHE}/.pin_${TGCALLS_PIN}"
fi
if [ ! -f "${TGCALLS_CACHE}/.lib_tgcalls.cmake" ]; then
  curl -fsSL "https://raw.githubusercontent.com/telegramdesktop/tdesktop/dev/Telegram/cmake/lib_tgcalls.cmake" -o "${TGCALLS_CACHE}/.lib_tgcalls.cmake"
fi
rsync -a --delete --exclude='/.git' --exclude='/.pin_*' --exclude='/.lib_tgcalls.cmake' "${TGCALLS_CACHE}/" "${SRC_LINUX}/Telegram/ThirdParty/tgcalls/"
cp -f "${TGCALLS_CACHE}/.lib_tgcalls.cmake" "${SRC_LINUX}/Telegram/cmake/lib_tgcalls.cmake"

# Sync lib_webrtc to the exact upstream tdesktop commit matching centos_env:latest's tg_owt
LIBWEBRTC_PIN="621a6557e3b5cb45f197970b9da93c0b0b68693c"
LIBWEBRTC_CACHE="/pg-linux/lib_webrtc-upstream"
if [ ! -f "${LIBWEBRTC_CACHE}/.pin_${LIBWEBRTC_PIN}" ]; then
  echo "==> Fetching upstream lib_webrtc @ ${LIBWEBRTC_PIN}..."
  rm -rf "${LIBWEBRTC_CACHE}"
  git init "${LIBWEBRTC_CACHE}"
  git -C "${LIBWEBRTC_CACHE}" remote add origin https://github.com/desktop-app/lib_webrtc.git
  git -C "${LIBWEBRTC_CACHE}" fetch --depth=1 origin "${LIBWEBRTC_PIN}"
  git -C "${LIBWEBRTC_CACHE}" reset --hard FETCH_HEAD
  touch "${LIBWEBRTC_CACHE}/.pin_${LIBWEBRTC_PIN}"
fi
rsync -a --delete --exclude='/.git' --exclude='/.pin_*' "${LIBWEBRTC_CACHE}/" "${SRC_LINUX}/Telegram/lib_webrtc/"

# Compat shim for legacy tdesktop (<=7.4.x) against tgcalls@158c681c; skipped on v7.6.1+
if grep -q 'requestAudioBroadcastPart' "${SRC_LINUX}/Telegram/SourceFiles/calls/group/calls_group_call.cpp" 2>/dev/null; then
python3 - "${SRC_LINUX}/Telegram/SourceFiles/calls/group/calls_group_call.cpp" <<'PY'
import re, sys
p = sys.argv[1]
s = open(p, 'r', encoding='utf-8').read()
stub = """#include <tgcalls/group/GroupInstanceCustomImpl.h>
namespace tgcalls {
struct BroadcastPart {
\tenum class Status { Success, NotReady, ResyncNeeded };
\tint64_t timestampMilliseconds = 0;
\tdouble responseTimestamp = 0.0;
\tStatus status = Status::NotReady;
\tstd::vector<uint8_t> data;
};
class BroadcastPartTask {
public:
\tvirtual ~BroadcastPartTask() = default;
\tvirtual void cancel() = 0;
};
} // namespace tgcalls"""
if "struct BroadcastPart {" not in s:
    s = s.replace("#include <tgcalls/group/GroupInstanceCustomImpl.h>", stub, 1)
s = re.sub(
    r'\s*\.requestCurrentTime\s*=\s*\[=.*?return result;\s*\},',
    '',
    s,
    flags=re.S,
)
s = re.sub(
    r'\s*\.requestAudioBroadcastPart\s*=\s*\[=.*?return result;\s*\},',
    '',
    s,
    flags=re.S,
)
s = re.sub(
    r'\s*\.requestVideoBroadcastPart\s*=\s*\[=.*?return result;\s*\},',
    '',
    s,
    flags=re.S,
)
s = s.replace('networkState.isTransitioningFromBroadcastToRtc', 'false')
s = s.replace('Mode::GroupConnectionModeBroadcast', 'Mode::GroupConnectionModeNone')
s = s.replace('}(), true, _rtmp);', '}());')
s = s.replace('}(), true, false);', '}());')
open(p, 'w', encoding='utf-8').write(s)
PY
fi

# Drop legacy tgcalls v1 InstanceImpl registration (removed in tgcalls@158c681c)
sed -i '/tgcalls::Register<tgcalls::InstanceImpl>/d' "${SRC_LINUX}/Telegram/SourceFiles/calls/calls_call.cpp"

echo "==> Ensuring local centos_env image with static libada.a..."
IMAGE="pixelgram/centos_env:local"
if ! docker image inspect "${IMAGE}" >/dev/null 2>&1; then
  docker build -t "${IMAGE}" - <<'DOCKERFILE'
FROM ghcr.io/telegramdesktop/tdesktop/centos_env:latest
USER root
RUN mkdir -p /usr/src/Libraries && \
    if [ ! -f /usr/local/lib64/libada.a ] && [ ! -f /usr/local/lib/libada.a ]; then \
      git clone -b v3.2.9 --depth=1 https://github.com/ada-url/ada.git /tmp/ada && \
      cmake -B /tmp/ada/build /tmp/ada -DADA_TESTING=OFF -DADA_TOOLS=OFF -DADA_INCLUDE_URL_PATTERN=OFF && \
      cmake --build /tmp/ada/build --parallel "$(nproc)" && \
      cmake --install /tmp/ada/build && \
      rm -rf /tmp/ada; \
    fi
DOCKERFILE
fi

# Boost 1.92 in centos_env:latest has header-only boost/regex.hpp in /usr/local/include without libboost_regex.a
if [ -d "${SRC_LINUX}/cmake/external/boost" ]; then
cat > "${SRC_LINUX}/cmake/external/boost/CMakeLists.txt" <<'EOF'
add_library(external_boost_regex INTERFACE IMPORTED GLOBAL)
add_library(desktop-app::external_boost_regex ALIAS external_boost_regex)

target_compile_definitions(external_boost_regex
INTERFACE
    BOOST_NO_INTRINSIC_WCHAR_T
    BOOST_REGEX_NO_W32
)

if (DESKTOP_APP_USE_PACKAGED)
    find_package(Boost COMPONENTS regex REQUIRED)
    target_link_libraries(external_boost_regex INTERFACE Boost::regex)
    return()
endif()

if (LINUX)
    target_include_directories(external_boost_regex SYSTEM
    INTERFACE
        /usr/local/include
    )
    return()
endif()

target_include_directories(external_boost_regex SYSTEM
INTERFACE
    ${libs_loc}/regex/include
)
EOF
fi

# Qt 6.12+ in centos_env:latest merged qwayland-generic + qwayland-egl into qwayland
# and folded Qt6WaylandEglClientHwIntegration into Qt6WaylandClient
if [ -f "${SRC_LINUX}/cmake/external/qt/CMakeLists.txt" ]; then
python3 - "${SRC_LINUX}/cmake/external/qt/CMakeLists.txt" <<'PY'
import sys
p = sys.argv[1]
s = open(p, 'r', encoding='utf-8').read()
old1 = """        plugins/platforms/${qt_lib_prefix}qwayland-generic
        plugins/platforms/${qt_lib_prefix}qwayland-egl"""
new1 = """        plugins/platforms/${qt_lib_prefix}qwayland"""
old2 = """        $<TARGET_OBJECTS:Qt${QT_VERSION_MAJOR}::QWaylandEglPlatformIntegrationPlugin_init>\n"""
old3 = """        lib/${qt_lib_prefix}Qt${QT_VERSION_MAJOR}WaylandEglClientHwIntegration\n"""
if old1 in s:
    s = s.replace(old1, new1)
if old2 in s:
    s = s.replace(old2, "")
if old3 in s:
    s = s.replace(old3, "")
open(p, 'w', encoding='utf-8').write(s)
PY
fi

# Drop legacy tgcalls v1 InstanceImpl registration (removed in tgcalls@158c681c)
sed -i '/tgcalls::Register<tgcalls::InstanceImpl>/d' "${SRC_LINUX}/Telegram/SourceFiles/calls/calls_call.cpp"

echo "==> Building universal static Linux Release binary inside ${IMAGE} (JOBS=${JOBS})..."
docker run --rm \
  -u 0:0 \
  -v "${SRC_LINUX}:/usr/src/tdesktop" \
  -v "${OUT_LINUX}:/usr/src/tdesktop/out" \
  -v "${CCACHE_LINUX}:/var/cache/ccache" \
  -e "CONFIG=Release" \
  -e "CCACHE_DISABLE=" \
  -e "CMAKE_BUILD_PARALLEL_LEVEL=${JOBS}" \
  -w /usr/src/tdesktop \
  "${IMAGE}" \
  bash -c '
    set -euo pipefail
    git config --global --add safe.directory "*" || true
    cd Telegram
    ./configure.sh \
      -D TDESKTOP_API_ID="$1" \
      -D TDESKTOP_API_HASH="$2" \
      -D DESKTOP_APP_USE_PACKAGED=OFF \
      -D DESKTOP_APP_DISABLE_AUTOUPDATE=ON \
      -D DESKTOP_APP_DISABLE_CRASH_REPORTS=ON \
      -D DESKTOP_APP_SPECIAL_TARGET=""
    cmake --build ../out --config Release --parallel "$3" -- -k 8
  ' _ "${API_ID}" "${API_HASH}" "${JOBS}"

BIN_PATH="${OUT_LINUX}/Release/Telegram"
if [ ! -x "${BIN_PATH}" ]; then
  BIN_PATH="$(find "${OUT_LINUX}" -maxdepth 3 -type f -executable \( -name 'Telegram' -o -name 'PixelGram' \) | head -n 1)"
fi
if [ -z "${BIN_PATH}" ] || [ ! -x "${BIN_PATH}" ]; then
  echo "Error: Built Linux binary not found in ${OUT_LINUX}" >&2
  exit 1
fi

echo "==> Built binary: ${BIN_PATH} ($(du -h "${BIN_PATH}" | awk '{print $1}'))"
bash "${REPO_ROOT}/packaging/linux/package-linux.sh" "${BIN_PATH}" "${VERSION}" "${REPO_ROOT}" "${RELEASE_OUT}"

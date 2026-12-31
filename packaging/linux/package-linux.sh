#!/usr/bin/env bash
set -euo pipefail

# Packages a compiled universal static PixelGram Linux binary into:
#   1. PixelGram-Linux-x64.tar.xz
#   2. PixelGram-Linux-x64.AppImage
#   3. pixelgram_<VERSION>_amd64.deb
#   4. SHA256SUMS-linux.txt
#
# Usage:
#   ./package-linux.sh <BINARY_PATH> <VERSION> <REPO_ROOT> <OUT_DIR>

BIN_PATH="${1:?Missing binary path}"
VERSION="${2:?Missing version (e.g. 13.5.30)}"
REPO_ROOT="${3:?Missing repo root}"
OUT_DIR="${4:?Missing output dir}"

ICON_256="${REPO_ROOT}/windows/Telegram/Resources/art/icon256.png"
if [ ! -f "${ICON_256}" ]; then
  ICON_256="/mnt/g/TBuild/tdesktop/Telegram/Resources/art/icon256.png"
fi
DESKTOP_SRC="${REPO_ROOT}/packaging/linux/org.pixelgram.desktop.desktop"

mkdir -p "${OUT_DIR}"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

STRIPPED_BIN="${WORK}/PixelGram"
cp -f "${BIN_PATH}" "${STRIPPED_BIN}"
chmod 755 "${STRIPPED_BIN}"
if command -v strip >/dev/null 2>&1; then
  echo "==> Stripping symbols ($(du -h "${STRIPPED_BIN}" | awk '{print $1}') before)..."
  strip --strip-unneeded "${STRIPPED_BIN}" || strip "${STRIPPED_BIN}" || true
  echo "    Stripped binary size: $(du -h "${STRIPPED_BIN}" | awk '{print $1}')"
fi
BIN_PATH="${STRIPPED_BIN}"

echo "==> Binary verification (ldd / GLIBC max symbol):"
ldd "${BIN_PATH}" || true
if command -v readelf >/dev/null 2>&1; then
  echo -n "    Max GLIBC symbol required: "
  readelf -Ws "${BIN_PATH}" 2>/dev/null | grep -oE 'GLIBC_[0-9]+\.[0-9]+(\.[0-9]+)?' | sort -uV | tail -n 5 | tr '\n' ' ' || true
  echo ""
fi

# 1. Universal portable .tar.xz
echo "==> [1/3] Creating PixelGram-Linux-x64.tar.xz..."
TAR_STAGE="${WORK}/tar/PixelGram"
mkdir -p "${TAR_STAGE}"
install -m 755 "${BIN_PATH}" "${TAR_STAGE}/PixelGram"
install -m 644 "${DESKTOP_SRC}" "${TAR_STAGE}/org.pixelgram.desktop.desktop"
install -m 644 "${ICON_256}" "${TAR_STAGE}/org.pixelgram.desktop.png"
tar -C "${WORK}/tar" -cJf "${OUT_DIR}/PixelGram-Linux-x64.tar.xz" PixelGram

# 2. Universal .AppImage (no FUSE needed during build via appimagetool --appimage-extract-and-run)
echo "==> [2/3] Creating PixelGram-Linux-x64.AppImage..."
APPDIR="${WORK}/PixelGram.AppDir"
mkdir -p "${APPDIR}/usr/bin" "${APPDIR}/usr/share/applications" "${APPDIR}/usr/share/icons/hicolor/256x256/apps"
install -m 755 "${BIN_PATH}" "${APPDIR}/usr/bin/PixelGram"
install -m 644 "${ICON_256}" "${APPDIR}/org.pixelgram.desktop.png"
install -m 644 "${ICON_256}" "${APPDIR}/usr/share/icons/hicolor/256x256/apps/org.pixelgram.desktop.png"
ln -sf "org.pixelgram.desktop.png" "${APPDIR}/.DirIcon"
cat > "${APPDIR}/org.pixelgram.desktop.desktop" <<'EOF'
[Desktop Entry]
Name=PixelGram
Comment=PixelGram — Material 3 Expressive Telegram Client
Exec=PixelGram -- %U
Icon=org.pixelgram.desktop
Terminal=false
StartupWMClass=PixelGram
Type=Application
Categories=Chat;Network;InstantMessaging;Qt;
MimeType=x-scheme-handler/tg;x-scheme-handler/tonsite;x-scheme-handler/ton;
Keywords=pixelgram;tg;chat;im;messaging;messenger;telegram;
SingleMainWindow=true
EOF
cp "${APPDIR}/org.pixelgram.desktop.desktop" "${APPDIR}/usr/share/applications/org.pixelgram.desktop.desktop"
cat > "${APPDIR}/AppRun" <<'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
exec "${HERE}/usr/bin/PixelGram" "$@"
EOF
chmod +x "${APPDIR}/AppRun"

APPIMAGETOOL="/pg-linux/tools/appimagetool-x86_64.AppImage"
if [ ! -x "${APPIMAGETOOL}" ]; then
  mkdir -p /pg-linux/tools
  curl -fsSL "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage" -o "${APPIMAGETOOL}"
  chmod +x "${APPIMAGETOOL}"
fi
ARCH=x86_64 "${APPIMAGETOOL}" --appimage-extract-and-run --no-appstream "${APPDIR}" "${OUT_DIR}/PixelGram-Linux-x64.AppImage"
chmod +x "${OUT_DIR}/PixelGram-Linux-x64.AppImage"

# 3. Debian / Ubuntu / Mint / Pop!_OS .deb (built cleanly with pure ar + tar, zero dpkg dependency)
echo "==> [3/3] Creating pixelgram_${VERSION}_amd64.deb..."
DEB_ROOT="${WORK}/deb/root"
DEB_CTRL="${WORK}/deb/ctrl"
mkdir -p \
  "${DEB_ROOT}/opt/pixelgram" \
  "${DEB_ROOT}/usr/bin" \
  "${DEB_ROOT}/usr/share/applications" \
  "${DEB_ROOT}/usr/share/icons/hicolor/256x256/apps" \
  "${DEB_CTRL}"
install -m 755 "${BIN_PATH}" "${DEB_ROOT}/opt/pixelgram/PixelGram"
ln -sf "/opt/pixelgram/PixelGram" "${DEB_ROOT}/usr/bin/pixelgram"
install -m 644 "${DESKTOP_SRC}" "${DEB_ROOT}/usr/share/applications/org.pixelgram.desktop.desktop"
install -m 644 "${ICON_256}" "${DEB_ROOT}/usr/share/icons/hicolor/256x256/apps/org.pixelgram.desktop.png"

INSTALLED_KB="$(du -sk "${DEB_ROOT}" | awk '{print $1}')"
cat > "${DEB_CTRL}/control" <<EOF
Package: pixelgram
Version: ${VERSION}
Section: net
Priority: optional
Architecture: amd64
Installed-Size: ${INSTALLED_KB}
Maintainer: anglezz <https://github.com/anglezz-awp/PixelGram>
Homepage: https://github.com/anglezz-awp/PixelGram
Depends: libc6 (>= 2.28), libglib2.0-0 | libglib2.0-0t64, libdbus-1-3, libfontconfig1, libfreetype6, libcairo2, libpango-1.0-0, libpangocairo-1.0-0, libpangoft2-1.0-0, libx11-6, libxcb1, libxcb-glx0, libxcb-xkb1, libxcb-randr0, libxcb-xfixes0, libxcb-shape0, libxcb-sync1, libwayland-client0, libgl1, libasound2 | libasound2t64
Description: PixelGram — Material 3 Expressive Telegram Desktop client
 Unofficial Telegram Desktop client with Material 3 Expressive UI,
 Ghost Mode, Anti-Delete archive, built-in WS-Proxy, LinkGuard,
 Auto-Reply, Profile Banners & Cloud Sync.
EOF
cat > "${DEB_CTRL}/postinst" <<'EOF'
#!/bin/sh
set -e
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database /usr/share/applications || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -f -t /usr/share/icons/hicolor || true
EOF
chmod 755 "${DEB_CTRL}/postinst"

printf '2.0\n' > "${WORK}/deb/debian-binary"
tar -C "${DEB_CTRL}" --owner=0 --group=0 -czf "${WORK}/deb/control.tar.gz" .
tar -C "${DEB_ROOT}" --owner=0 --group=0 -cJf "${WORK}/deb/data.tar.xz" .
DEB_FILE="${OUT_DIR}/pixelgram_${VERSION}_amd64.deb"
rm -f "${DEB_FILE}"
(cd "${WORK}/deb" && ar rcs "${DEB_FILE}" debian-binary control.tar.gz data.tar.xz)

# 4. SHA256SUMS
echo "==> Generating SHA256SUMS-linux.txt..."
(
  cd "${OUT_DIR}"
  sha256sum \
    "PixelGram-Linux-x64.tar.xz" \
    "PixelGram-Linux-x64.AppImage" \
    "pixelgram_${VERSION}_amd64.deb" \
    > "SHA256SUMS-linux.txt"
)
ls -lh "${OUT_DIR}"
cat "${OUT_DIR}/SHA256SUMS-linux.txt"

#!/usr/bin/env bash
set -euo pipefail

# PixelGram Universal Linux Installer (works on any x86_64 distro)
# Installs portable static binary to ~/.local/opt/pixelgram, symlink to ~/.local/bin/pixelgram,
# desktop entry & icon to ~/.local/share/applications and ~/.local/share/icons.
# Usage:
#   curl -fsSL https://raw.githubusercontent.com/anglezz-awp/PixelGram/main/packaging/linux/install.sh | bash

REPO="anglezz-awp/PixelGram"
INSTALL_DIR="${HOME}/.local/opt/pixelgram"
BIN_DIR="${HOME}/.local/bin"
APP_DIR="${HOME}/.local/share/applications"
ICON_DIR="${HOME}/.local/share/icons/hicolor/256x256/apps"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "${TMP_DIR}"' EXIT

if [ "$(uname -m)" != "x86_64" ]; then
  echo "Error: PixelGram Linux currently supports x86_64 only (detected $(uname -m))." >&2
  exit 1
fi

for cmd in curl tar xz; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Error: required tool '$cmd' not found. Please install it first." >&2
    exit 1
  fi
done

echo "==> Fetching latest PixelGram release info..."
RELEASE_JSON="$(curl -fsSL -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/${REPO}/releases/latest")"
TAG="$(printf '%s\n' "$RELEASE_JSON" | grep -m1 '"tag_name"' | sed -E 's/.*"tag_name"[[:space:]]*:[[:space:]]*"([^"]+)".*/\1/')"
ARCHIVE_URL="$(printf '%s\n' "$RELEASE_JSON" | grep '"browser_download_url"' | grep -m1 'PixelGram-Linux-x64\.tar\.xz' | sed -E 's/.*"browser_download_url"[[:space:]]*:[[:space:]]*"([^"]+)".*/\1/')"
SUMS_URL="$(printf '%s\n' "$RELEASE_JSON" | grep '"browser_download_url"' | grep -m1 'SHA256SUMS.*\.txt' | sed -E 's/.*"browser_download_url"[[:space:]]*:[[:space:]]*"([^"]+)".*/\1/' || true)"

if [ -z "${ARCHIVE_URL}" ]; then
  echo "Error: No PixelGram-Linux-x64.tar.xz asset found in release ${TAG}." >&2
  exit 1
fi

echo "==> Downloading PixelGram ${TAG}..."
curl -fL --progress-bar "${ARCHIVE_URL}" -o "${TMP_DIR}/PixelGram-Linux-x64.tar.xz"

if [ -n "${SUMS_URL}" ] && command -v sha256sum >/dev/null 2>&1; then
  echo "==> Verifying SHA-256 checksum..."
  curl -fsSL "${SUMS_URL}" -o "${TMP_DIR}/SHA256SUMS.txt" || true
  EXPECTED="$(grep -i 'PixelGram-Linux-x64\.tar\.xz' "${TMP_DIR}/SHA256SUMS.txt" | awk '{print tolower($1)}' | head -n 1 || true)"
  if [ -n "${EXPECTED}" ]; then
    ACTUAL="$(sha256sum "${TMP_DIR}/PixelGram-Linux-x64.tar.xz" | awk '{print tolower($1)}')"
    if [ "${EXPECTED}" != "${ACTUAL}" ]; then
      echo "Error: SHA-256 mismatch! Expected ${EXPECTED}, got ${ACTUAL}" >&2
      exit 1
    fi
    echo "    SHA-256 OK."
  fi
fi

echo "==> Installing to ${INSTALL_DIR}..."
mkdir -p "${INSTALL_DIR}" "${BIN_DIR}" "${APP_DIR}" "${ICON_DIR}"
tar -xJf "${TMP_DIR}/PixelGram-Linux-x64.tar.xz" -C "${TMP_DIR}"
BIN_SRC="$(find "${TMP_DIR}" -maxdepth 3 -type f \( -name 'PixelGram' -o -name 'Telegram' \) | head -n 1)"
if [ -z "${BIN_SRC}" ]; then
  echo "Error: PixelGram binary not found inside archive." >&2
  exit 1
fi

install -m 755 "${BIN_SRC}" "${INSTALL_DIR}/PixelGram"
ln -sf "${INSTALL_DIR}/PixelGram" "${BIN_DIR}/pixelgram"

ICON_SRC="$(find "${TMP_DIR}" -maxdepth 3 -type f \( -name 'org.pixelgram.desktop.png' -o -name 'icon256.png' \) | head -n 1 || true)"
if [ -n "${ICON_SRC}" ]; then
  install -m 644 "${ICON_SRC}" "${ICON_DIR}/org.pixelgram.desktop.png"
fi

cat > "${APP_DIR}/org.pixelgram.desktop.desktop" <<EOF
[Desktop Entry]
Name=PixelGram
Comment=PixelGram — Material 3 Expressive Telegram Client
TryExec=${INSTALL_DIR}/PixelGram
Exec=${INSTALL_DIR}/PixelGram -- %U
Icon=org.pixelgram.desktop
Terminal=false
StartupWMClass=PixelGram
Type=Application
Categories=Chat;Network;InstantMessaging;Qt;
MimeType=x-scheme-handler/tg;x-scheme-handler/tonsite;x-scheme-handler/ton;
Keywords=pixelgram;tg;chat;im;messaging;messenger;telegram;
Actions=quit;
SingleMainWindow=true
X-GNOME-UsesNotifications=true
X-GNOME-SingleWindow=true

[Desktop Action quit]
Exec=${INSTALL_DIR}/PixelGram -quit
Name=Quit PixelGram
Icon=application-exit
EOF

command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "${APP_DIR}" >/dev/null 2>&1 || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -f -t "${HOME}/.local/share/icons/hicolor" >/dev/null 2>&1 || true

echo ""
echo "PixelGram ${TAG} installed!"
echo "Launch from your application menu or run: ${BIN_DIR}/pixelgram"
case ":${PATH}:" in
  *":${BIN_DIR}:"*) ;;
  *) echo "Tip: add ~/.local/bin to your PATH to run 'pixelgram' directly." ;;
esac

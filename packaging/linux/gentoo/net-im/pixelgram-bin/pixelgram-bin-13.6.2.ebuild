# Copyright 2026-2027 PixelGram Contributors
# Distributed under the terms of the GNU General Public License v3 or later

EAPI=8

inherit desktop xdg

DESCRIPTION="Material 3 Expressive Telegram Desktop client with Ghost Mode, Anti-Delete & built-in WS-Proxy"
HOMEPAGE="https://github.com/anglezz-awp/PixelGram"
SRC_URI="https://github.com/anglezz-awp/PixelGram/releases/download/v${PV}/PixelGram-Linux-x64.tar.xz -> PixelGram-Linux-x64-${PV}.tar.xz"

S="${WORKDIR}/PixelGram"

LICENSE="GPL-3+"
SLOT="0"
KEYWORDS="~amd64"
IUSE="pipewire pulseaudio wayland"
RESTRICT="strip"

RDEPEND="
	dev-libs/glib:2
	media-libs/alsa-lib
	media-libs/fontconfig
	media-libs/freetype:2
	media-libs/libglvnd
	sys-apps/dbus
	sys-libs/zlib
	x11-libs/cairo
	x11-libs/libX11
	x11-libs/libxcb:=
	x11-libs/pango
	pipewire? ( media-video/pipewire )
	pulseaudio? ( media-libs/libpulse )
	wayland? (
		dev-libs/wayland
		gui-apps/wl-clipboard
	)
"

QA_PREBUILT="opt/pixelgram/PixelGram"

src_install() {
	exeinto /opt/pixelgram
	doexe PixelGram
	dosym ../../opt/pixelgram/PixelGram /usr/bin/pixelgram

	if [[ -f org.pixelgram.desktop.desktop ]]; then
		sed -i 's|^Exec=PixelGram|Exec=/usr/bin/pixelgram|' org.pixelgram.desktop.desktop || die
		domenu org.pixelgram.desktop.desktop
	fi

	if [[ -f org.pixelgram.desktop.png ]]; then
		newicon -s 256 org.pixelgram.desktop.png org.pixelgram.desktop.png
	fi
}

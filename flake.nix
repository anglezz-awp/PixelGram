{
  description = "PixelGram — Material 3 Expressive Telegram Desktop client with Ghost Mode, Anti-Delete & built-in WS-Proxy";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      version = "13.6.3";

      mkPixelGram = pkgs:
        let
          runtimeLibs = with pkgs; [
            alsa-lib
            dbus
            gtk3
            libGL
            libappindicator-gtk3
            libpulseaudio
            pipewire
            vulkan-loader
            wayland
          ];
        in
        pkgs.stdenv.mkDerivation {
          pname = "pixelgram";
          inherit version;

          src = pkgs.fetchurl {
            url = "https://github.com/anglezz-awp/PixelGram/releases/download/v${version}/PixelGram-Linux-x64.tar.xz";
            hash = "sha256-ouiqU3GICStGyo058ycw/h0sQrncGONG1UTGnuD9Cq4=";
          };

          nativeBuildInputs = with pkgs; [
            autoPatchelfHook
            makeWrapper
          ];

          buildInputs = with pkgs; [
            alsa-lib
            cairo
            dbus
            fontconfig
            freetype
            glib
            libGL
            libffi
            libxkbcommon
            pango
            pcre2
            stdenv.cc.cc.lib
            systemd
            util-linux
            wayland
            xorg.libX11
            xorg.libxcb
            xorg.xcbutil
            xorg.xcbutilcursor
            xorg.xcbutilimage
            xorg.xcbutilkeysyms
            xorg.xcbutilrenderutil
            xorg.xcbutilwm
            zlib
          ];

          sourceRoot = "PixelGram";

          dontConfigure = true;
          dontBuild = true;
          dontStrip = true;

          installPhase = ''
            runHook preInstall

            install -Dm755 PixelGram "$out/libexec/pixelgram/PixelGram"
            mkdir -p "$out/bin"
            makeWrapper "$out/libexec/pixelgram/PixelGram" "$out/bin/pixelgram" \
              --prefix LD_LIBRARY_PATH : "${pkgs.lib.makeLibraryPath runtimeLibs}" \
              --prefix PATH : "${pkgs.lib.makeBinPath (with pkgs; [ wl-clipboard xclip ])}"
            ln -s "$out/bin/pixelgram" "$out/bin/PixelGram"

            if [ -f org.pixelgram.desktop.desktop ]; then
              install -Dm644 org.pixelgram.desktop.desktop \
                "$out/share/applications/org.pixelgram.desktop.desktop"
              substituteInPlace "$out/share/applications/org.pixelgram.desktop.desktop" \
                --replace-quiet "Exec=PixelGram" "Exec=$out/bin/pixelgram"
            fi

            if [ -f org.pixelgram.desktop.png ]; then
              install -Dm644 org.pixelgram.desktop.png \
                "$out/share/icons/hicolor/256x256/apps/org.pixelgram.desktop.png"
            fi

            runHook postInstall
          '';

          meta = with pkgs.lib; {
            description = "Material 3 Expressive Telegram Desktop client with Ghost Mode, Anti-Delete & built-in WS-Proxy";
            homepage = "https://github.com/anglezz-awp/PixelGram";
            license = licenses.gpl3Plus;
            platforms = [ "x86_64-linux" ];
            mainProgram = "pixelgram";
            sourceProvenance = [ sourceTypes.binaryNativeCode ];
          };
        };
    in
    {
      packages.${system} = rec {
        pixelgram = mkPixelGram nixpkgs.legacyPackages.${system};
        default = pixelgram;
      };

      apps.${system}.default = {
        type = "app";
        program = "${self.packages.${system}.default}/bin/pixelgram";
      };

      overlays.default = final: _prev: {
        pixelgram = mkPixelGram final;
      };
    };
}

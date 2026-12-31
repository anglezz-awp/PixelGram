#!/usr/bin/env bash
set -euo pipefail

# Runs inside dedicated WSL2 distro 'PGLinuxBuild' whose ext4.vhdx lives on E:\PGLinux\wsl-root\
# Zero writes to C: drive, native ext4 speed for Docker overlay2 & C++ Ninja builds.

mkdir -p /pg-linux/docker-data /pg-linux/src /pg-linux/out /pg-linux/ccache /pg-linux/tools /mnt/e/PGLinux/release

if ! command -v dockerd >/dev/null 2>&1 || ! command -v rsync >/dev/null 2>&1 || ! command -v ar >/dev/null 2>&1; then
  pacman -Syu --noconfirm --needed docker rsync squashfs-tools binutils
fi

mkdir -p /etc/docker
cat > /etc/docker/daemon.json <<'EOF'
{
  "data-root": "/pg-linux/docker-data",
  "storage-driver": "overlay2"
}
EOF

if ! docker info >/dev/null 2>&1; then
  nohup dockerd >/pg-linux/dockerd.log 2>&1 &
  for i in $(seq 1 30); do
    if docker info >/dev/null 2>&1; then break; fi
    sleep 1
  done
fi

docker info --format 'Docker Engine {{.ServerVersion}} Root={{.DockerRootDir}} Driver={{.Driver}}'
docker pull ghcr.io/telegramdesktop/tdesktop/centos_env:latest
docker run --rm ghcr.io/telegramdesktop/tdesktop/centos_env:latest g++ --version
df -h /

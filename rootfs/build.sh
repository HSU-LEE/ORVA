#!/bin/bash
# Creates the Debian base archive that the app unpacks. Usage: build.sh arm64|amd64 rootfs-dir out.tar.xz
# rootfs-dir: debootstrap --variant=minbase --include=ca-certificates,sudo,xz-utils,gpg,curl trixie <dir>
set -e
rm -f "$3"
tar -C "$2" --format=gnu --hard-dereference --numeric-owner --sort=name \
  --exclude='./dev/*' --exclude='./proc/*' --exclude='./sys/*' --exclude='./var/cache/apt/archives/*.deb' \
  --exclude='./var/lib/apt/lists/*' --exclude='./usr/share/man/*' --exclude='./usr/share/locale/*' --exclude='./debootstrap' \
  -cf - . | xz -T0 -6 > "$3"
ls -l "$3"

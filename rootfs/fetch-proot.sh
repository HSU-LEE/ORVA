#!/bin/bash
# Fetches PRoot (GPL-2.0) and its libraries from Termux and lays them out as APK native libraries.
set -e
cd "$(dirname "$0")/.."; T=$(mktemp -d); B=https://packages.termux.dev/apt/termux-main
one() { # termux-arch jniLibs-dir
  curl -fs $B/dists/stable/main/binary-$1/Packages -o $T/P-$1; mkdir -p $T/$1 "$2"
  for p in proot libtalloc libandroid-shmem; do
    read -r f h < <(awk -v p=$p '$1=="Package:"{q=($2==p)} q&&$1=="Filename:"{f=$2} q&&$1=="SHA256:"{print f,$2; exit}' $T/P-$1)
    curl -fs $B/$f -o $T/$1.deb; echo "$h  $T/$1.deb" | sha256sum -c --quiet; dpkg-deb -x $T/$1.deb $T/$1
  done
  U=$T/$1/data/data/com.termux/files/usr
  cp $U/bin/proot "$2/libproot.so"; cp $U/libexec/proot/loader "$2/libproot_loader.so"
  [ -e $U/libexec/proot/loader32 ] && cp $U/libexec/proot/loader32 "$2/libproot_loader32.so"
  cp -L $U/lib/libtalloc.so.2.*.* "$2/libtalloc.so"; cp $U/lib/libandroid-shmem.so "$2/"
  patchelf --replace-needed libtalloc.so.2 libtalloc.so --remove-rpath "$2/libproot.so"
  patchelf --set-soname libtalloc.so "$2/libtalloc.so"; chmod 755 "$2"/*
}
one aarch64 app/src/tab/jniLibs/arm64-v8a & one x86_64 app/src/emu/jniLibs/x86_64 & wait

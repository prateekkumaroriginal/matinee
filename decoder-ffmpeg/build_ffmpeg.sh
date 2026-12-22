#!/bin/bash
# Rebuilds the FFmpeg static libraries bundled in src/main/jni/ffmpeg.
# Audio decoders only, default (LGPL 2.1+) configuration: no --enable-gpl, no --enable-nonfree.
#
# Usage: build_ffmpeg.sh <ffmpeg release/6.0 checkout> <ndk path>
set -eu
SRC="$(cd "$1" && pwd)"
NDK="$2"
OUT="$(cd "$(dirname "$0")" && pwd)/src/main/jni/ffmpeg"
API=26
case "$(uname -s)" in Darwin) HOST=darwin-x86_64 ;; *) HOST=linux-x86_64 ;; esac
BIN="$NDK/toolchains/llvm/prebuilt/$HOST/bin"
# FFmpeg records its configure flags in the libraries, so tools are found through PATH and the prefix
# is a fixed name. That keeps folder names from the build machine out of the result.
export PATH="$BIN:$PATH"
JOBS="$(nproc 2>/dev/null || sysctl -n hw.ncpu)"
DECODERS="mp3 ac3 eac3 dca truehd mlp alac vorbis opus flac amrnb amrwb pcm_mulaw pcm_alaw"

build() { # abi, triple, configure args...
  local abi="$1" triple="$2"; shift 2
  local enable=""
  for d in $DECODERS; do enable="$enable --enable-decoder=$d"; done
  cd "$SRC"
  make distclean >/dev/null 2>&1 || true
  ./configure \
    --prefix=/ffmpeg \
    --target-os=android --enable-cross-compile \
    --cc="${triple}${API}-clang" --cxx="${triple}${API}-clang++" \
    --nm=llvm-nm --ar=llvm-ar --ranlib=llvm-ranlib --strip=llvm-strip \
    --disable-debug --enable-static --disable-shared --enable-pic --enable-small \
    --disable-doc --disable-programs --disable-everything \
    --disable-avdevice --disable-avformat --disable-swscale --disable-postproc --disable-avfilter \
    --disable-symver --enable-swresample --disable-v4l2-m2m --disable-vulkan \
    $enable "$@"
  make -j"$JOBS"
  local stage; stage="$(mktemp -d)"
  make install-libs install-headers DESTDIR="$stage"
  rm -rf "$OUT/$abi"
  mkdir -p "$OUT/$abi/lib"
  cp "$stage"/ffmpeg/lib/*.a "$OUT/$abi/lib/"
  cp -R "$stage/ffmpeg/include" "$OUT/$abi/include"
  rm -rf "$stage"
}

build arm64-v8a   aarch64-linux-android    --arch=aarch64 --cpu=armv8-a
build armeabi-v7a armv7a-linux-androideabi --arch=arm --cpu=armv7-a \
  --extra-cflags="-march=armv7-a -mfloat-abi=softfp"
build x86_64      x86_64-linux-android     --arch=x86_64 --cpu=x86-64 --disable-asm

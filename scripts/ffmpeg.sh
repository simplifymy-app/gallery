#!/bin/sh
set -eu

VERSION=n7.1.1
DECODERS="h264 hevc mpeg4 msmpeg4v2 msmpeg4v3 mpeg2video vc1 mjpeg mp2"
ABIS="arm64-v8a armeabi-v7a x86_64"

root=$(cd "$(dirname "$0")/.." && pwd)
api=$(sed -n 's/^minSdk = "\([0-9]*\)"/\1/p' "$root/gradle/libs.versions.toml")
ndk_version=$(sed -n 's/.*ndkVersion = "\(.*\)".*/\1/p' "$root/app/build.gradle.kts")
ndk="${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}/ndk/$ndk_version"
[ -d "$ndk" ] || { echo "NDK $ndk_version is missing, install it with: sdkmanager \"ndk;$ndk_version\""; exit 1; }
toolchain=$(echo "$ndk"/toolchains/llvm/prebuilt/*/bin)
src="$root/ffmpeg/src"
out="$root/ffmpeg/android"

if [ ! -d "$src" ]; then
    git clone --depth 1 --branch "$VERSION" https://github.com/FFmpeg/FFmpeg.git "$src"
fi
source_maps="-ffile-prefix-map=$src=ffmpeg -ffile-prefix-map=$(cd "$src" && pwd -P)=ffmpeg"

decoders=""
for decoder in $DECODERS; do decoders="$decoders --enable-decoder=$decoder"; done

for abi in $ABIS; do
    case $abi in
        arm64-v8a) arch=aarch64 cpu=armv8-a target=aarch64-linux-android ;;
        armeabi-v7a) arch=arm cpu=armv7-a target=armv7a-linux-androideabi ;;
        x86_64) arch=x86_64 cpu=x86-64 target=x86_64-linux-android ;;
    esac
    build="$root/ffmpeg/build/$abi"
    mkdir -p "$build"
    (
        cd "$build"
        "$src/configure" \
            --prefix="$out/$abi" \
            --target-os=android --arch="$arch" --cpu="$cpu" --enable-cross-compile \
            --cc="$toolchain/$target$api-clang" \
            --nm="$toolchain/llvm-nm" --ar="$toolchain/llvm-ar" \
            --ranlib="$toolchain/llvm-ranlib" --strip="$toolchain/llvm-strip" \
            --extra-cflags="-ffunction-sections -fdata-sections $source_maps" \
            --enable-static --disable-shared --enable-pic --enable-small \
            --disable-everything --disable-autodetect --enable-pthreads \
            --disable-programs --disable-doc --disable-network \
            --disable-avdevice --disable-avformat --disable-avfilter \
            --disable-swresample --disable-swscale \
            --disable-x86asm \
            $decoders
        make -j"$(nproc 2>/dev/null || sysctl -n hw.ncpu)"
        make install
    )
done

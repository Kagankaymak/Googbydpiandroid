#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
ndk_dir="${ANDROID_NDK_HOME:-$sdk_dir/ndk/28.2.13676358}"
if [[ ! -x "$ndk_dir/ndk-build" ]]; then
    echo "Android NDK 28.2.13676358 bulunamadı. ANDROID_HOME veya ANDROID_NDK_HOME ayarlayın." >&2
    exit 1
fi
ndk_dir="$(cd "$ndk_dir" && pwd)"

checkout_dependency() {
    local directory="$1" url="$2" revision="$3"
    if [[ ! -e "$directory/.git" ]]; then
        git init "$directory"
    fi
    if ! git -C "$directory" rev-parse --verify HEAD >/dev/null 2>&1; then
        git -C "$directory" fetch --depth 1 "$url" "$revision"
        git -C "$directory" checkout --detach FETCH_HEAD
    fi
    if [[ "$(git -C "$directory" rev-parse HEAD)" != "$revision" ]]; then
        echo "$directory beklenen sürümde değil: $revision" >&2
        exit 1
    fi
}

hev_dir=app/src/main/jni/hev-socks5-tunnel
# Keep this revision in sync with the JNI signatures in TProxyService.kt.
checkout_dependency "$hev_dir" https://github.com/heiher/hev-socks5-tunnel.git \
    5733d18037359e790dce01ea867a4ae8cabde113
git -C "$hev_dir" submodule update --init --recursive --depth 1
checkout_dependency byedpi-src https://github.com/hufrea/byedpi.git \
    97bdf6b4735ae0d004bed76aee4af0372cd55ab7

main_dir="$PWD/app/src/main"
libs_dir="$main_dir/jniLibs"
"$ndk_dir/ndk-build" -C "$main_dir" APP_MODULES=hev-socks5-tunnel \
    NDK_OUT="$main_dir/obj" NDK_LIBS_OUT="$libs_dir" -j"$(nproc)"

toolchain="$ndk_dir/toolchains/llvm/prebuilt/linux-x86_64/bin"
ciadpi_sources=(byedpi-src/{packets,main,conev,proxy,desync,mpool,extend}.c)

build_ciadpi() {
    local abi="$1" compiler="$2"
    mkdir -p "$libs_dir/$abi"
    "$toolchain/$compiler" -D_DEFAULT_SOURCE -std=c99 -O2 -fPIE -pie \
        -Wl,-z,max-page-size=16384 "${ciadpi_sources[@]}" -lm \
        -o "$libs_dir/$abi/libciadpi.so"
}

build_ciadpi arm64-v8a aarch64-linux-android24-clang
build_ciadpi armeabi-v7a armv7a-linux-androideabi24-clang

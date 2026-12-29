#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

DEST_DIR="app/src/main/jniLibs/arm64-v8a"
ASSETS_DIR="app/src/main/assets"
mkdir -p "$DEST_DIR" "$ASSETS_DIR"

# Remove any legacy glibc libraries and stale baked-in engine from jniLibs
rm -f "$DEST_DIR"/libld_glibc.so "$DEST_DIR"/libglibc_*.so "$DEST_DIR"/libagy_engine.so

echo "==> Staging CA bundle..."
if [ -f "tools/cacert.pem" ]; then
    cp -f "tools/cacert.pem" "$ASSETS_DIR/cacert.pem"
fi

echo "==> Staging Debian bookworm arm64 glibc runtime..."
GLIBC_BUNDLE="tools/glibc-bookworm-arm64.tar.gz"
GLIBC_BUNDLE_SHA256="0c8b8653083087278e9a76cb0425a115d3a4b0da2f92bde5ce0dac653a69d102"

LIBC6_URL="https://deb.debian.org/debian/pool/main/g/glibc/libc6_2.36-9+deb12u14_arm64.deb"
LIBC6_SHA256="01f4330719fd4f65580e16ea5a0527f372fca750e8f588d26deaf09f2d3b1cf4"
LIBSTDCPP_URL="https://deb.debian.org/debian/pool/main/g/gcc-12/libstdc++6_12.2.0-14+deb12u1_arm64.deb"
LIBSTDCPP_SHA256="26e138c677a985775331373828a6c286c551ff397cb735d00e2383cb273d1cb2"
LIBGCC_URL="https://deb.debian.org/debian/pool/main/g/gcc-12/libgcc-s1_12.2.0-14+deb12u1_arm64.deb"
LIBGCC_SHA256="576926b283613db80168ddf76380a3bd877602778cf0d226caa7bfbfa71eacf3"

if [ ! -f "$GLIBC_BUNDLE" ] || ! echo "$GLIBC_BUNDLE_SHA256  $GLIBC_BUNDLE" | sha256sum -c - >/dev/null 2>&1; then
    echo "Fetching and verifying Debian bookworm arm64 packages..."
    TMP_DEB_DIR="$(mktemp -d)"
    trap 'rm -rf "$TMP_DEB_DIR"' EXIT
    curl -fsSL --retry 3 --retry-delay 2 "$LIBC6_URL" -o "$TMP_DEB_DIR/libc6.deb"
    curl -fsSL --retry 3 --retry-delay 2 "$LIBSTDCPP_URL" -o "$TMP_DEB_DIR/libstdcpp.deb"
    curl -fsSL --retry 3 --retry-delay 2 "$LIBGCC_URL" -o "$TMP_DEB_DIR/libgcc.deb"

    echo "$LIBC6_SHA256  $TMP_DEB_DIR/libc6.deb" | sha256sum -c -
    echo "$LIBSTDCPP_SHA256  $TMP_DEB_DIR/libstdcpp.deb" | sha256sum -c -
    echo "$LIBGCC_SHA256  $TMP_DEB_DIR/libgcc.deb" | sha256sum -c -

    mkdir -p "$TMP_DEB_DIR/ext" "$TMP_DEB_DIR/pkg"
    dpkg-deb -x "$TMP_DEB_DIR/libc6.deb" "$TMP_DEB_DIR/ext"
    dpkg-deb -x "$TMP_DEB_DIR/libstdcpp.deb" "$TMP_DEB_DIR/ext"
    dpkg-deb -x "$TMP_DEB_DIR/libgcc.deb" "$TMP_DEB_DIR/ext"

    for lib in ld-linux-aarch64.so.1 libc.so.6 libm.so.6 libdl.so.2 libpthread.so.0 libutil.so.1 librt.so.1 libresolv.so.2 libnss_dns.so.2 libnss_files.so.2 libgcc_s.so.1; do
        cp -L "$TMP_DEB_DIR/ext/lib/aarch64-linux-gnu/$lib" "$TMP_DEB_DIR/pkg/$lib"
    done
    cp -L "$TMP_DEB_DIR/ext/usr/lib/aarch64-linux-gnu/libstdc++.so.6" "$TMP_DEB_DIR/pkg/libstdc++.so.6"
    chmod 0755 "$TMP_DEB_DIR/pkg/"*
    tar --sort=name --mtime='UTC 2026-04-27' --owner=0 --group=0 --numeric-owner \
        -czf "$GLIBC_BUNDLE" -C "$TMP_DEB_DIR/pkg" $(ls -1 "$TMP_DEB_DIR/pkg" | sort)
    echo "$GLIBC_BUNDLE_SHA256  $GLIBC_BUNDLE" | sha256sum -c -
    rm -rf "$TMP_DEB_DIR"
    trap - EXIT
fi
cp -f "$GLIBC_BUNDLE" "$ASSETS_DIR/glibc-bookworm-arm64.tar.gz"

echo "==> Staging PRoot and Loader binaries (ARM64)..."
if [ -f "tools/proot-arm64.tar.gz" ]; then
    echo "Extracting tools/proot-arm64.tar.gz..."
    tar -xzf "tools/proot-arm64.tar.gz" -C "$DEST_DIR"
    chmod 0755 "$DEST_DIR"/libproot*.so
else
    PROOT_BASE_URL="https://raw.githubusercontent.com/GlobalTechInfo/RedTerm/main/app/src/main/jniLibs/arm64-v8a"
    for bin in libproot.so libproot-loader.so libproot-loader32.so; do
        if [ -f "tools/$bin" ]; then
            cp -f "tools/$bin" "$DEST_DIR/$bin"
        else
            echo "Fetching $bin from upstream..."
            curl -fsSL --retry 3 --retry-delay 2 "$PROOT_BASE_URL/$bin" -o "$DEST_DIR/$bin"
        fi
        chmod 0755 "$DEST_DIR/$bin"
    done
fi

echo "✅ All native binaries successfully prepared:"
ls -lh "$DEST_DIR"

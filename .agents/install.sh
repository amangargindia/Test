#!/usr/bin/env bash
set -euo pipefail

SDK="${ANDROID_HOME:-/opt/android-sdk}"

sed -i '/case \$- in/,/esac/d' "$HOME/.bashrc" 2>/dev/null || true
grep -qxF "export ANDROID_HOME=$SDK" "$HOME/.bashrc" || echo "export ANDROID_HOME=$SDK" >> "$HOME/.bashrc"
grep -qxF "export ANDROID_SDK_ROOT=$SDK" "$HOME/.bashrc" || echo "export ANDROID_SDK_ROOT=$SDK" >> "$HOME/.bashrc"
grep -qxF "export PATH=\$PATH:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools" "$HOME/.bashrc" || echo "export PATH=\$PATH:$SDK/cmdline-tools/latest/bin:$SDK/platform-tools" >> "$HOME/.bashrc"

if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$SDK"
  tmpzip="$(mktemp)"
  curl -sSL -o "$tmpzip" https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  tmpextract="$(mktemp -d)"
  unzip -q -o "$tmpzip" -d "$tmpextract"
  rm -rf "$SDK/cmdline-tools/latest"
  mkdir -p "$SDK/cmdline-tools/latest"
  mv "$tmpextract/cmdline-tools/"* "$SDK/cmdline-tools/latest/"
  rm -rf "$tmpzip" "$tmpextract"
fi

PACKAGES=()
[ -d "$SDK/platform-tools" ] || PACKAGES+=("platform-tools")
[ -d "$SDK/platforms/android-36" ] || PACKAGES+=("platforms;android-36")
[ -d "$SDK/build-tools/36.0.0" ] || PACKAGES+=("build-tools;36.0.0")
[ -d "$SDK/build-tools/35.0.0" ] || PACKAGES+=("build-tools;35.0.0")
[ -d "$SDK/ndk/27.0.12077973" ] || PACKAGES+=("ndk;27.0.12077973")
[ -d "$SDK/cmake/3.22.1" ] || PACKAGES+=("cmake;3.22.1")

if [ "${#PACKAGES[@]}" -gt 0 ]; then
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null || true
  "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "${PACKAGES[@]}" >/dev/null
fi

printf 'sdk.dir=%s\n' "$SDK" > local.properties

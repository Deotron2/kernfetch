#!/usr/bin/env bash
# Google Play için AAB ve telefonda denemek için APK üretir; ikisi de versions/ klasörüne sürüm numarasıyla konur.
# İlk çalıştırmada Play yükleme anahtarı oluşturur (yukleme-anahtari.jks). Yedekle; git'e girmez.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
cd "$DIR"

command -v java >/dev/null || { echo "Java bulunamadı. Gerekli: JDK 21" >&2; exit 1; }
[ -f local.properties ] || echo "sdk.dir=$ANDROID_HOME" > local.properties

if [ ! -f imza.properties ]; then
    echo "→ Play yükleme anahtarı oluşturuluyor"
    PASS="$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)"
    keytool -genkeypair -keystore yukleme-anahtari.jks -alias yukleme -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$PASS" -keypass "$PASS" -dname "CN=Kernfetch" >/dev/null 2>&1
    printf 'storeFile=yukleme-anahtari.jks\nstorePassword=%s\nkeyAlias=yukleme\nkeyPassword=%s\n' "$PASS" "$PASS" > imza.properties
    chmod 600 yukleme-anahtari.jks imza.properties
fi

echo "→ Derleniyor"
./gradlew --quiet bundleRelease assembleRelease
VERSION="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
mkdir -p versions
cp app/build/outputs/bundle/release/app-release.aab "versions/Kernfetch-$VERSION.aab"
cp app/build/outputs/apk/release/app-release.apk "versions/Kernfetch-$VERSION.apk"
echo "✓ Play için: $DIR/versions/Kernfetch-$VERSION.aab"
echo "✓ Telefonda denemek için: $DIR/versions/Kernfetch-$VERSION.apk"
# Waydroid açıksa hemen oraya da kur (hızlı deneme için)
if command -v waydroid >/dev/null && waydroid status 2>/dev/null | grep -q "Session:.*RUNNING"; then
    "$DIR/waydroid.sh" "$VERSION" || true
fi

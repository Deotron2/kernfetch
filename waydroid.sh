#!/usr/bin/env bash
# APK'yı Waydroid'e kurar. Sürüm verilmezse versions/ içindeki en yeni APK kurulur.
#   ./waydroid.sh            en yeni sürüm
#   ./waydroid.sh 1.7.0      belirli sürüm
set -euo pipefail
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -n "${1:-}" ]; then APK="$DIR/versions/Kernfetch-$1.apk"; else APK="$(ls -v "$DIR"/versions/*.apk | tail -1)"; fi
waydroid status | grep -q "Session:.*RUNNING" || { echo "Waydroid oturumu kapalı. Açmak için: waydroid session start" >&2; exit 1; }
waydroid app install "$APK"
echo "✓ Waydroid'e kuruldu: $(basename "$APK")"

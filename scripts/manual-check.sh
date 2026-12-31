#!/usr/bin/env bash
# MOD の人の手の確認（M6f-7H-7）の準備: 開発の起動（run/）と配布 JAR の起動（build/packagedRun/client）の
# ゲームのディレクトリに、ワールド・確認用のデータパックと資源パック（scripts/manual/）・外部メディアを許す設定を置く。
# 手順は docs/TEST_SPEC_MANUAL_7H7.html。起動は IntelliJ か gradlew。
#
#   bash scripts/manual-check.sh [<コピーするワールドの名前>]
#
# ワールドは run/saves/<コピーするワールドの名前>（既定 New World）を saves/efcheck へコピーする。無ければ起動して作る（クリエイティブ・
# スーパーフラット・チート有効。フォルダの名前を efcheck に）。既にあるワールド・設定は上書きしない（データパックと資源パックだけは毎回置き直す）。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SOURCE_WORLD="${1:-New World}"
WORLD="efcheck"

prepare() { # $1 = ゲームのディレクトリ
  local game="$1"
  mkdir -p "$game/saves" "$game/resourcepacks" "$game/config"
  if [ ! -d "$game/saves/$WORLD" ]; then
    if [ -d "$ROOT/run/saves/$SOURCE_WORLD" ]; then
      cp -R "$ROOT/run/saves/$SOURCE_WORLD" "$game/saves/$WORLD"
      rm -f "$game/saves/$WORLD/session.lock"
    else
      echo "[manual-check] ワールド $ROOT/run/saves/$SOURCE_WORLD が無い: $game で起動して作る（フォルダの名前は $WORLD）"
    fi
  fi
  if [ -d "$game/saves/$WORLD" ]; then
    rm -rf "$game/saves/$WORLD/datapacks/efcheck"
    mkdir -p "$game/saves/$WORLD/datapacks"
    cp -R "$ROOT/scripts/manual/datapack" "$game/saves/$WORLD/datapacks/efcheck"
  fi
  rm -rf "$game/resourcepacks/efcheck"
  cp -R "$ROOT/scripts/manual/resourcepack" "$game/resourcepacks/efcheck"
  rm -f "$game/resourcepacks/efcheck/assets/efcheck/textures/check_v2.png"
  cp "$ROOT/scripts/manual/resourcepack/assets/efcheck/textures/check_v2.png" "$game/check_v2.png" # 読み直しの確認で check.png に上書きする
  if [ ! -f "$game/options.txt" ] && [ -f "$ROOT/run/options.txt" ]; then cp "$ROOT/run/options.txt" "$game/options.txt"; fi
  touch "$game/options.txt"
  if grep -q '^resourcePacks:' "$game/options.txt"; then
    grep -q 'file/efcheck' "$game/options.txt" || sed -i 's/^resourcePacks:.*/resourcePacks:["vanilla","mod_resources","file\/efcheck"]/' "$game/options.txt"
  else
    echo 'resourcePacks:["vanilla","mod_resources","file/efcheck"]' >> "$game/options.txt"
  fi
  if [ -f "$game/config/enderframelib.json" ]; then
    sed -i 's/"enableExternalWebMedia": *false/"enableExternalWebMedia": true/' "$game/config/enderframelib.json"
  else
    printf '{\n  "Media": {\n    "enableExternalWebMedia": true\n  }\n}\n' > "$game/config/enderframelib.json"
  fi
  echo "[manual-check] 用意した: $game（ワールド $WORLD・データパック efcheck・資源パック efcheck・外部メディア許可）"
}

prepare "$ROOT/run"
prepare "$ROOT/build/packagedRun/client"
echo "[manual-check] 起動: IntelliJ の実行の設定「Client」（開発）・Gradle のタスク runPackagedClient（配布 JAR。/ef dev も使う項目は -PefDevtools -PefGametest を付ける）。手順は docs/TEST_SPEC_MANUAL_7H7.html"

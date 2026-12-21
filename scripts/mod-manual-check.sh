#!/usr/bin/env bash
# MOD の人の手の確認（M6f-7H-7）の準備: リポジトリの mod/ の開発の起動（mod/run）と配布 JAR の起動（mod/build/packagedRun/client）の
# ゲームのディレクトリに、世界・確認用のデータパックと資源パック（scripts/mod-manual/）・外部メディアを許す設定を置く。
# 手順は mod/docs/TEST_SPEC_MANUAL_7H7.html。起動は IntelliJ（mod/ を Gradle のプロジェクトとして繋ぐ）か mod/ の gradlew。
#
#   .\gradlew.bat publishForMod                 # エンジンをローカル Maven へ（MOD が引く）
#   bash scripts/mod-manual-check.sh [<写す世界の名前>]
#
# 世界は mod/run/saves/<写す世界の名前>（既定 New World）を saves/efcheck へ写す。無ければ起動して作る（クリエイティブ・
# スーパーフラット・チート有効。フォルダの名前を efcheck に）。既にある世界・設定は上書きしない（データパックと資源パックだけは毎回置き直す）。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SOURCE_WORLD="${1:-New World}"
WORLD="efcheck"

prepare() { # $1 = ゲームのディレクトリ
  local game="$1"
  mkdir -p "$game/saves" "$game/resourcepacks" "$game/config"
  if [ ! -d "$game/saves/$WORLD" ]; then
    if [ -d "$ROOT/mod/run/saves/$SOURCE_WORLD" ]; then
      cp -R "$ROOT/mod/run/saves/$SOURCE_WORLD" "$game/saves/$WORLD"
      rm -f "$game/saves/$WORLD/session.lock"
    else
      echo "[mod-manual] 世界 $ROOT/mod/run/saves/$SOURCE_WORLD が無い: $game で起動して作る（フォルダの名前は $WORLD）"
    fi
  fi
  if [ -d "$game/saves/$WORLD" ]; then
    rm -rf "$game/saves/$WORLD/datapacks/efcheck"
    mkdir -p "$game/saves/$WORLD/datapacks"
    cp -R "$ROOT/scripts/mod-manual/datapack" "$game/saves/$WORLD/datapacks/efcheck"
  fi
  rm -rf "$game/resourcepacks/efcheck"
  cp -R "$ROOT/scripts/mod-manual/resourcepack" "$game/resourcepacks/efcheck"
  rm -f "$game/resourcepacks/efcheck/assets/efcheck/textures/check_v2.png"
  cp "$ROOT/scripts/mod-manual/resourcepack/assets/efcheck/textures/check_v2.png" "$game/check_v2.png" # 読み直しの確認で check.png に上書きする
  if [ ! -f "$game/options.txt" ] && [ -f "$ROOT/mod/run/options.txt" ]; then cp "$ROOT/mod/run/options.txt" "$game/options.txt"; fi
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
  echo "[mod-manual] 用意した: $game（世界 $WORLD・データパック efcheck・資源パック efcheck・外部メディア許可）"
}

prepare "$ROOT/mod/run"
prepare "$ROOT/mod/build/packagedRun/client"
echo "[mod-manual] 起動: IntelliJ の実行の設定「Client」（開発）・Gradle のタスク runPackagedClient（配布 JAR）。手順は mod/docs/TEST_SPEC_MANUAL_7H7.html"

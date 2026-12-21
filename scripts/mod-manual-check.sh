#!/usr/bin/env bash
# MOD の人の手の確認（M6f-7H-7）の準備: 候補で組んだ MOD の作業場所に、開発の起動と配布 JAR の起動の 2 つのゲームのディレクトリを用意し、
# 世界・確認用のデータパックと資源パック（scripts/mod-manual/）・外部メディアを許す設定を置き、起動の 2 つのスクリプトを書く。
# 手順は mod/docs/TEST_SPEC_MANUAL_7H7.md。
#
#   EFL_MOD_WORK=<作業場所> EFL_BULIX_CANDIDATE=<版> bash scripts/mod-standalone.sh   # 先に組んで試験を通す
#   bash scripts/mod-manual-check.sh <作業場所> [<世界の名前>]                          # この準備
#   bash <作業場所>/run-packaged.sh     # 配布 JAR の起動（MOD の JAR だけを mods に置く）
#   bash <作業場所>/run-dev.sh          # 開発の起動（JEI と開発用の見本〈/efdev・/efdevc〉が載る）
#
# 世界は mod/run/saves/<世界の名前>（既定 New World）を写す。無ければ起動して作る（クリエイティブ・スーパーフラット・チート有効）。
# 既にある世界・設定は上書きしない（データパックと資源パックだけは毎回置き直す）。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${1:?作業場所（EFL_MOD_WORK と同じ）を渡す}"
WORLD="${2:-New World}"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) WORK="$(cd "$WORK" && pwd -W)" ;; # D:/… の形（gradlew.bat に渡す --args の中の @ファイルは変換されない）
  *) WORK="$(cd "$WORK" && pwd)" ;;
esac
[ -f "$WORK/mod-candidate.tsv" ] || { echo "[mod-manual] $WORK/mod-candidate.tsv が無い（先に EFL_BULIX_CANDIDATE を付けて mod-standalone.sh を回す）"; exit 2; }
VERSION="$(head -1 "$WORK/mod-candidate.tsv" | sed -n 's/.*エンジン候補 \([^。]*\)。.*/\1/p')"
[ -n "$VERSION" ] || { echo "[mod-manual] mod-candidate.tsv から候補の版を読めない"; exit 2; }
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) GRADLEW="./gradlew.bat" ;;
  *) GRADLEW="bash ./gradlew" ;;
esac

prepare() { # $1 = ゲームのディレクトリ
  local game="$1"
  mkdir -p "$game/saves" "$game/resourcepacks" "$game/config"
  if [ ! -d "$game/saves/$WORLD" ]; then
    if [ -d "$ROOT/mod/run/saves/$WORLD" ]; then
      cp -R "$ROOT/mod/run/saves/$WORLD" "$game/saves/"
      rm -f "$game/saves/$WORLD/session.lock"
    else
      echo "[mod-manual] 世界 $ROOT/mod/run/saves/$WORLD が無い: $game で起動して作る"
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

cd "$WORK/mod"
# 配布 JAR の起動のディレクトリと引数のファイルを作る（mods には MOD の JAR だけを置く）
$GRADLEW --console=plain -q -Pbulix.repo="$WORK/repo" -Pbulix_version="$VERSION" preparePackagedClientRun stagePackagedClientMods
prepare "$WORK/mod/run"
prepare "$WORK/mod/build/packagedRun/client"

ARGS="--quickPlaySingleplayer \\\"$WORLD\\\" --width 1600 --height 900"
cat > "$WORK/run-packaged.sh" <<EOF
#!/usr/bin/env bash
# 配布 JAR の起動（エンジン候補 $VERSION。ゲームのディレクトリ $WORK/mod/build/packagedRun/client）
cd "$WORK/mod"
exec $GRADLEW --console=plain -Pbulix.repo="$WORK/repo" -Pbulix_version=$VERSION runPackagedClient --args="@$WORK/mod/build/moddev/packagedClientRunProgramArgs.txt $ARGS"
EOF
cat > "$WORK/run-dev.sh" <<EOF
#!/usr/bin/env bash
# 開発の起動（エンジン候補 $VERSION・JEI・開発用の見本。ゲームのディレクトリ $WORK/mod/run）
cd "$WORK/mod"
exec $GRADLEW --console=plain -Pbulix.repo="$WORK/repo" -Pbulix_version=$VERSION -PefJei runClient --args="@$WORK/mod/build/moddev/clientRunProgramArgs.txt $ARGS"
EOF
chmod +x "$WORK/run-packaged.sh" "$WORK/run-dev.sh"
echo "[mod-manual] 起動: bash $WORK/run-packaged.sh ／ bash $WORK/run-dev.sh（手順は mod/docs/TEST_SPEC_MANUAL_7H7.md）"

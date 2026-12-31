#!/usr/bin/env bash
# 専用サーバーに 2 人でつなぐ実機の確認: サーバーと 2 つのクライアントを起こし、スクリプト DuoCheck（src/devTest の compat）を流して、合否を出す。
#
#   bash scripts/duo-check.sh [<Minecraft の版。既定は 1.21.1>] [gradlew へ渡す引数…]
#
# 起動先は build/（ほかの版は build/mc-<版>/）の duoServer・duoDev・duoWatcher。サーバーのワールドは毎回作り直す。画像は起動先の compat/。
# Minecraft を 3 つ起こすので、1 版ずつ、ほかの Minecraft が動いていないときに流す。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
MC="${1:-1.21.1}"
[ $# -gt 0 ] && shift
ARGS=(--console=plain "$@")
OUT=build
PORT=25571
if [ "$MC" != 1.21.1 ]; then
  ARGS+=("-Pmc=$MC")
  OUT="build/mc-$MC"
fi
GRADLE=./gradlew
[ -n "${WINDIR:-}" ] && GRADLE=./gradlew.bat

# 素材の一覧もここで作る（起動ごとの Gradle に任せると、同じファイルを 2 つが同時に作って片方が落ちる）
"$GRADLE" "${ARGS[@]}" -q devTestClasses downloadAssets

SERVER="$OUT/duoServer"
MEET="$ROOT/$OUT/duoMeet"
rm -rf "$SERVER/world" "$SERVER/stop" "$MEET"
mkdir -p "$SERVER" "$MEET"
cat > "$SERVER/server.properties" <<PROPERTIES
server-ip=127.0.0.1
server-port=$PORT
online-mode=false
enforce-secure-profile=false
level-type=minecraft\:flat
generate-structures=false
gamemode=creative
difficulty=peaceful
spawn-protection=0
view-distance=6
allow-flight=true
pause-when-empty-seconds=0
white-list=false
PROPERTIES
# 本人確認をしないサーバーでの Dev の UUID（"OfflinePlayer:Dev" から決まる）
echo '[{"uuid":"380df991-f603-344c-a090-369bad2a924a","name":"Dev","level":4,"bypassesPlayerLimit":false}]' > "$SERVER/ops.json"
if command -v cygpath > /dev/null; then MEET_ARG="$(cygpath -m "$MEET")"; else MEET_ARG="$MEET"; fi

"$GRADLE" "${ARGS[@]}" runMcworldServer -PefDir=duoServer > "$SERVER.log" 2>&1 &
SERVER_JOB=$!
JOBS=()
rm -f "$OUT/duoDev.log" "$OUT/duoWatcher.log"
for user in Dev Watcher; do
  timeout 420 "$GRADLE" "${ARGS[@]}" runMcworldClient "-PefDir=duo$user" "-PefUser=$user" \
    "-PefJvm=compat.check=duo,compat.server=127.0.0.1:$PORT,compat.meet=$MEET_ARG" > "$OUT/duo$user.log" 2>&1 &
  JOBS+=($!)
  # 2 つの起動は同じ引数ファイル（build/…/moddev）を使うので、先の Java がログを出し始めてから次を起こす
  for _ in $(seq 120); do grep -aq '^\[[0-9:]*\]' "$OUT/duo$user.log" && break; sleep 0.5; done
done
wait "${JOBS[@]}" || true
touch "$SERVER/stop" # DuoServer が見て、サーバーを止める
wait "$SERVER_JOB" || true

BAD=0
for user in Dev Watcher; do
  LOG="$OUT/duo$user.log"
  echo "== $MC $user: 合 $(grep -ac '\[compat\] 合' "$LOG" || true) 否 $(grep -ac '\[compat\] 否' "$LOG" || true)"
  grep -aE '\[compat\] (否|値|止まった)' -A1 "$LOG" | sed 's/.*\[compat\]/ /' || true
  if ! grep -aq '\[compat\] 終わり' "$LOG" || grep -aq '\[compat\] 否' "$LOG"; then BAD=1; fi
done
echo "== $MC サーバーの警告と誤り（この MOD のもの）"
grep -aE '/(WARN|ERROR)\]' "$SERVER.log" | grep -aE '\[EnderFrameLib|en\.EnderFrame' | grep -av "'duo_big' is too large\|duo/huge.png is not sent" || echo "  無し"
exit "$BAD"

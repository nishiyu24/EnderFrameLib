#!/usr/bin/env bash
# MOD の検査。固定したエンジン（engine.lock.tsv）だけで組み、試験（配布 JAR の検査を含む）と、ソース・配布 JAR の両方の
# GameTest サーバーを回す。最後に、組んだ配布 JAR を最も新しい NeoForge（gradle.properties の neo_newest_version）でも動かす。CI（.github/workflows/build.yml）と手元で同じものを使う。
#
#   bash scripts/check.sh                 # build runGameTestServer runPackagedGameTestServer と、最も新しい NeoForge での runPackagedGameTestServer
#   bash scripts/check.sh test            # Gradle のタスクを選ぶ
#   BULIX_SOURCE=<ディレクトリか URL> bash scripts/check.sh     # エンジンの取得先を替える（照合は同じ）
#   bash scripts/check.sh --engine <Maven の置き場所> <版> [タスク…]   # 公開前のエンジンで試す（照合しない。候補の判定には使わない）
#
# 終わったら、配布 JAR と内包した JAR の大きさと SHA-256 を build/mod-jar.tsv に書く。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
engine=''
if [ "${1:-}" = --engine ]; then
  [ $# -ge 3 ] && [ -d "$2" ] || { echo "使い方: $0 --engine <Maven の置き場所> <版> [タスク…]" >&2; exit 2; }
  case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) engine="$(cd "$2" && pwd -W)" ;; *) engine="$(cd "$2" && pwd)" ;; esac
  version="$3"; shift 3
fi
tasks=("$@")
newest=''
if [ ${#tasks[@]} -eq 0 ]; then
  tasks=(build runGameTestServer runPackagedGameTestServer)
  newest="$(sed -n 's/^neo_newest_version=//p' gradle.properties | tr -d '\r')"
  [ -n "$newest" ] || { echo "gradle.properties に neo_newest_version が無い" >&2; exit 2; }
fi
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) gradlew=(./gradlew.bat); here="$(pwd -W)" ;;
  *) gradlew=(bash ./gradlew); here="$(pwd)" ;;
esac

if [ -n "$engine" ]; then
  echo "[check] 固定していないエンジン $version（$engine）で試す"
else
  bash scripts/engine-repo.sh build/engine-repo
  engine="$here/build/engine-repo"; version="$(bash scripts/engine-repo.sh --version)"
fi
run() { "${gradlew[@]}" --console=plain --stacktrace -Pbulix.repo="$engine" -Pbulix_version="$version" "$@"; }
run "${tasks[@]}"
if [ -n "$newest" ]; then
  echo "[check] 組んだ配布 JAR を NeoForge $newest で動かす"
  run -PefNeo="$newest" runPackagedGameTestServer
fi

jars=(build/libs/*.jar)
[ -f "${jars[0]}" ] || exit 0
java scripts/JarDigest.java "${jars[@]}" | tee build/mod-jar.tsv

#!/usr/bin/env bash
# MOD の検査。固定したエンジン（engine.lock.tsv）だけで組み、試験（配布 JAR の検査を含む）と、ソース・配布 JAR の両方の
# GameTest サーバーを回す。CI（.github/workflows/build.yml）と手元で同じものを使う。
#
#   bash scripts/check.sh                 # build runGameTestServer runPackagedGameTestServer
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
[ ${#tasks[@]} -eq 0 ] && tasks=(build runGameTestServer runPackagedGameTestServer)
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
"${gradlew[@]}" --console=plain --stacktrace -Pbulix.repo="$engine" -Pbulix_version="$version" "${tasks[@]}"

jars=(build/libs/*.jar)
[ -f "${jars[0]}" ] || exit 0
java scripts/JarDigest.java "${jars[@]}" | tee build/mod-jar.tsv

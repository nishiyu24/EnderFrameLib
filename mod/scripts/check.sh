#!/usr/bin/env bash
# MOD の検査。固定したエンジン（engine.lock.tsv）だけで組み、試験（配布 JAR の検査を含む）と、ソース・配布 JAR の両方の
# GameTest サーバーを回す。CI（.github/workflows/build.yml）と手元で同じものを使う。
#
#   bash scripts/check.sh                 # build runGameTestServer runPackagedGameTestServer
#   bash scripts/check.sh test            # Gradle のタスクを選ぶ
#   BULIX_SOURCE=<ディレクトリか URL> bash scripts/check.sh     # エンジンの取得先を替える（照合は同じ）
#
# 終わったら、配布 JAR と内包した JAR の大きさと SHA-256 を build/mod-jar.tsv に書く。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
tasks=("$@")
[ ${#tasks[@]} -eq 0 ] && tasks=(build runGameTestServer runPackagedGameTestServer)
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) gradlew=(./gradlew.bat); here="$(pwd -W)" ;;
  *) gradlew=(bash ./gradlew); here="$(pwd)" ;;
esac

bash scripts/engine-repo.sh build/engine-repo
"${gradlew[@]}" --console=plain --stacktrace -Pbulix.repo="$here/build/engine-repo" \
  -Pbulix_version="$(bash scripts/engine-repo.sh --version)" "${tasks[@]}"

jars=(build/libs/*.jar)
[ -f "${jars[0]}" ] || exit 0
java scripts/JarDigest.java "${jars[@]}" | tee build/mod-jar.tsv

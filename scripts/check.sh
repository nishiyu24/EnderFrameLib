#!/usr/bin/env bash
# MOD の検査。固定したエンジン（engine.lock.tsv）だけで組み、試験（配布 JAR の検査を含む）と、ソース・配布 JAR の両方の
# GameTest サーバー（配布 JAR は、本体だけと、DevTools の JAR を足した形の 2 回）を回し、組んだ配布 JAR を最も新しい NeoForge（gradle.properties の neo_newest_version）でも動かす。続けて、ほかの版の Minecraft
# （src/mc/<版>.properties）の JAR を組み、ソースと配布 JAR の GameTest サーバーを回す。KubeJS のある版は、KubeJS と一緒の起動でも回す。
# コピーして使うサンプル（examples/）も、組んだ JAR で組んで動かす。CI（.github/workflows/build.yml）と手元で同じものを使う。
#
#   bash scripts/check.sh                 # 全ての版の Minecraft の検査
#   bash scripts/check.sh --mc 26.1.2     # 1 つの版だけ（1.21.1 も書ける。CI は版ごとのジョブに分ける）
#   bash scripts/check.sh test            # 1.21.1 で、Gradle のタスクを選ぶ
#   BULIX_SOURCE=<ディレクトリか URL> bash scripts/check.sh     # エンジンの取得先を替える（照合は同じ）
#   bash scripts/check.sh --engine <Maven の置き場所> <版> [タスク…]   # 公開前のエンジンで試す（照合しない。候補の判定には使わない）
#
# 終わったら、配布 JAR と内包した JAR の大きさと SHA-256 を build/mod-jar.tsv（ほかの版は build/mc-<版>/mod-jar.tsv）に書く。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
value() { sed -n "s/^$1=//p" "$2" | tr -d '\r'; }
base="$(value minecraft_version gradle.properties)"
only=''
if [ "${1:-}" = --mc ]; then
  [ $# -ge 2 ] && { [ "$2" = "$base" ] || [ -f "src/mc/$2.properties" ]; } || { echo "使い方: $0 --mc <$base か、src/mc/<版>.properties のある版>" >&2; exit 2; }
  only="$2"; shift 2
fi
engine=''
if [ "${1:-}" = --engine ]; then
  [ $# -ge 3 ] && [ -d "$2" ] || { echo "使い方: $0 --engine <Maven の置き場所> <版> [タスク…]" >&2; exit 2; }
  case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) engine="$(cd "$2" && pwd -W)" ;; *) engine="$(cd "$2" && pwd)" ;; esac
  version="$3"; shift 3
fi
tasks=("$@")
if [ ${#tasks[@]} -gt 0 ] && [ -n "$only" ] && [ "$only" != "$base" ]; then echo "タスクを選べるのは $base だけ（ほかの版は ./gradlew -Pmc=$only <タスク>）" >&2; exit 2; fi
newest='' others=''
if [ ${#tasks[@]} -eq 0 ]; then
  tasks=(build runGameTestServer runPackagedGameTestServer)
  others=1
  newest="$(value neo_newest_version gradle.properties)"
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
kubejs() { # $1 = 版の値のファイル。KubeJS のある版だけ、サンプルのスクリプト（src/devTest/kubejs）を KubeJS と一緒に動かす
  local values="$1"; shift
  [ -n "$(value kubejs_version "$values")" ] || return 0
  echo "[check] KubeJS と一緒に起動し、サンプルのスクリプトを動かす"
  run "$@" -PefKubejs runGameTestServer
}
example() { # サンプルの MOD（examples/tiny-quarry。EF11-4）を、いま組んだ MOD を発行した物だけで組み、その GameTest を回す
  echo "[check] サンプルの MOD を組んで動かす"
  run publish
  local out; out="$(mktemp)"
  (cd examples/tiny-quarry && "${gradlew[@]}" --console=plain --stacktrace -Penderframelib_repo="$here/build/repo" -Pbulix_repo="$engine" build runGameTestServer) | tee "$out"
  grep -qE 'All [1-9][0-9]* required tests passed' "$out" || { echo "サンプルの MOD の GameTest が流れていない" >&2; exit 1; }
  grep -qF 'EnderFrameLib DevTools Initialized.' "$out" || { echo "サンプルの MOD の開発の起動に、DevTools が載っていない" >&2; exit 1; }
  rm -f "$out"
}
digest() { # $1 = 作った物の場所
  local jars=("$1"/libs/*.jar)
  if [ -f "${jars[0]}" ]; then java scripts/JarDigest.java "${jars[@]}" | tee "$1/mod-jar.tsv"; fi
}
if [ -z "$only" ] || [ "$only" = "$base" ]; then
  run "${tasks[@]}"
  if [ -n "$newest" ]; then
    echo "[check] DevTools の JAR も置いて動かす"
    run -PefDevtools runPackagedGameTestServer
    echo "[check] 組んだ配布 JAR を NeoForge $newest で動かす"
    run -PefNeo="$newest" runPackagedGameTestServer
    kubejs gradle.properties
    example
  fi
  digest build
fi
[ -n "$others" ] || exit 0
for values in src/mc/*.properties; do
  mc="$(basename "$values" .properties)"
  [ -z "$only" ] || [ "$only" = "$mc" ] || continue
  needs="$(value engine "$values")"
  if [ -n "$needs" ] && [ "$needs" != "$version" ]; then
    echo "[check] Minecraft $mc は、エンジン $needs が出るまで飛ばす（今は $version）"
    continue
  fi
  echo "[check] Minecraft $mc"
  run -Pmc="$mc" assemble runGameTestServer runPackagedGameTestServer
  run -Pmc="$mc" -PefDevtools runPackagedGameTestServer
  kubejs "$values" -Pmc="$mc"
  digest "build/mc-$mc"
done

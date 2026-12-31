#!/usr/bin/env bash
# MOD の検査が使うエンジンの置き場所（Maven の形）を作る。engine.lock.tsv に書いた版の 3 成果物（JAR・POM・GMM）だけを取り、
# 大きさと SHA-256 を照合する。1 つでも欠けるか違えば、置き場所を作らずに止まる。エンジンのソースやローカル Maven は使わない。
#
#   bash scripts/engine-repo.sh <置き場所>          # できた置き場所を -Pbulix.repo に、版を -Pbulix_version に渡す
#   bash scripts/engine-repo.sh --version           # 固定した版だけを出す
#
# 取得先は BULIX_SOURCE（ディレクトリか URL）。既定は Bulix の GitHub の公開物。Maven の形（<群>/<名前>/<版>/<ファイル>）と、
# ファイルが平らに並ぶ形（GitHub の公開物）のどちらでもよい。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCK="$ROOT/engine.lock.tsv"
version="$(awk -F'\t' '$1 == "# version" { print $2 }' "$LOCK" | tr -d '\r')"
[ -n "$version" ] || { echo "[engine-repo] $LOCK に版が無い" >&2; exit 2; }
if [ "${1:-}" = --version ]; then echo "$version"; exit 0; fi
[ $# -eq 1 ] || { echo "使い方: $0 <置き場所> | --version" >&2; exit 2; }
out="$1"
if [ -e "$out" ] && [ ! -f "$out/.engine-repo" ] && [ -n "$(ls -A "$out")" ]; then
  echo "[engine-repo] $out は空でなく、このツールが作った置き場所でもない" >&2; exit 2
fi
source="${BULIX_SOURCE:-https://github.com/bulixengine/bulix/releases/download/v$version}"
source="${source%/}"
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT

fetch() { # $1 = 取得先からの道、$2 = 書き先
  case "$source" in
    http://*|https://*)
      # 再試行は自分で回す: curl 8.14 は --retry を付けると 404 でも 0 を返す。22（サーバーが断った）は繰り返しても変わらない
      local code
      for _ in 1 2 3; do
        code=0; curl -fsSL --max-time 120 -o "$2" "$source/$1" 2>/dev/null || code=$?
        [ "$code" = 0 ] && [ -f "$2" ] && return 0
        [ "$code" = 22 ] && return 1
        sleep 2
      done
      return 1 ;;
    *) [ -f "$source/$1" ] && cp "$source/$1" "$2" ;;
  esac
}

count=0
names=()
while IFS=$'\t' read -r coordinate file size sha; do
  case "$coordinate" in \#*|'') continue ;; esac
  sha="${sha%$'\r'}"
  IFS=: read -r group artifact v <<< "$coordinate"
  [ "$v" = "$version" ] || { echo "[engine-repo] $file の版 $v が固定した版 $version と違う" >&2; exit 2; }
  path="${group//.//}/$artifact/$v"
  mkdir -p "$tmp/repo/$path"
  fetch "$path/$file" "$tmp/repo/$path/$file" || fetch "$file" "$tmp/repo/$path/$file" \
    || { echo "[engine-repo] $file を取れない（$source）" >&2; exit 1; }
  got="$(sha256sum "$tmp/repo/$path/$file" | cut -d' ' -f1)"
  [ "$(wc -c < "$tmp/repo/$path/$file" | tr -d ' ')" = "$size" ] && [ "$got" = "$sha" ] \
    || { echo "[engine-repo] $file が engine.lock.tsv の記録と違う（$got ≠ $sha）" >&2; exit 1; }
  count=$((count + 1))
  case " ${names[*]-} " in *" $group:$artifact "*) ;; *) names+=("$group:$artifact") ;; esac
done < "$LOCK"
[ "$count" -gt 0 ] || { echo "[engine-repo] $LOCK に成果物が無い" >&2; exit 2; }

# jarJar の範囲の解決が読む版の目録。この版だけを持つ
for n in "${names[@]}"; do
  group="${n%%:*}"; artifact="${n#*:}"
  printf '<?xml version="1.0" encoding="UTF-8"?>\n<metadata>\n  <groupId>%s</groupId>\n  <artifactId>%s</artifactId>\n  <versioning>\n    <latest>%s</latest>\n    <release>%s</release>\n    <versions>\n      <version>%s</version>\n    </versions>\n  </versioning>\n</metadata>\n' \
    "$group" "$artifact" "$version" "$version" "$version" > "$tmp/repo/${group//.//}/$artifact/maven-metadata.xml"
done
touch "$tmp/repo/.engine-repo"
rm -rf -- "$out"
mkdir -p "$(dirname "$out")"
mv "$tmp/repo" "$out"
echo "[engine-repo] Bulix $version の $count ファイルを照合した: $out"

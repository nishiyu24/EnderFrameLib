#!/usr/bin/env bash
# 分割までのつなぎ（M6a-5C で消す）: ci-linux.sh の最後に、今のエンジンで MOD を単独で組み・試験する。$1 = ci-linux の作業ディレクトリ
set -u
work="$1/../mod-standalone"
env -u DISPLAY -u WAYLAND_DISPLAY -u XDG_RUNTIME_DIR EFL_MOD_WORK="$work" bash scripts/mod-standalone.sh
status=$?
if [ -d "$work/mod" ]; then java scripts/CiSummarizeTests.java --plain "$work/mod" || true; fi
exit "$status"

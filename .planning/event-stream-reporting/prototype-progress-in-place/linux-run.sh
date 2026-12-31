#!/bin/bash
# PROTOTYPE - throwaway. Runs one Mill command under a pseudo-terminal made by `script`.
# Usage: ./linux-run.sh <name> <cols> <rows> <mill args...>   PROTO_* variables pass through.
cd "$(dirname "$0")" || exit 1
name=$1 cols=$2 rows=$3; shift 3
rm -rf "runs/$name"; mkdir -p "runs/$name"
printf '{"cols": %s, "rows": %s, "terminal": "linux script", "args": "%s", "route": "%s"}\n' "$cols" "$rows" "$*" "$PROTO_ROUTE" >"runs/$name/meta.json"
export PROTO_OUT="$PWD/runs/$name"
script -q -e -c "stty cols $cols rows $rows; ${PROTO_PREFIX:-} ./mill.sh $*" /dev/null </dev/null | python3 tsrec.py "runs/$name/chunks.jsonl"

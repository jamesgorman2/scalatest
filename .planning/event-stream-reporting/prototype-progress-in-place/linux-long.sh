#!/bin/bash
# PROTOTYPE - throwaway. More than 60 s with no terminal: 130 tests of 500 ms.
cd "$(dirname "$0")" || exit 1
export PROTO_LINES=1 PROTO_TESTS=130
for route in none ticker line-keep own-line header log-cr raw-live; do
  d=runs/linux-long-$route; rm -rf $d; mkdir -p $d
  PROTO_OUT=$PWD/$d PROTO_ROUTE=$route ./mill.sh --no-daemon scalatest/test a.test b.test c.test >$d/stdout.txt 2>$d/stderr.txt </dev/null
done

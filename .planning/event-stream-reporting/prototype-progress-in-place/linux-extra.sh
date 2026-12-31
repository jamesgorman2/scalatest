#!/bin/bash
# PROTOTYPE - throwaway. Reruns of cases whose daemon ended with the last `script` pseudo-terminal, and the redirected and long cases.
cd "$(dirname "$0")" || exit 1
export PROTO_LINES=1
T="scalatest/test a.test b.test c.test"
r() { sleep 3; PROTO_ROUTE=$2 ./linux-run.sh "$@"; }
one() { local route=$1 name=$2; shift 2; sleep 3; PROTO_ROUTE=$route ./linux-run.sh "$name" "$@"; }
one ticker linux-daemon-ticker 160 40 $T
one line-keep linux-daemon-80x24-line-keep 80 24 $T
one own-line linux-daemon-80x24-own-line 80 24 $T
one header linux-daemon-0x0-header 0 0 $T
one raw-live linux-daemon-0x0-raw-live 0 0 $T
one raw-paused linux-daemon-0x0-raw-paused 0 0 $T
one header linux-daemon-tickertrue-header 160 40 --ticker true $T
for n in 1 2 3; do
  one line-keep linux-daemon-line-keep-$n 160 40 $T
  one own-line linux-daemon-own-line-$n 160 40 $T
  one header linux-daemon-header-$n 160 40 $T
  one raw-paused linux-daemon-raw-paused-$n 160 40 $T
done
unset PROTO_LINES
one raw-paused linux-daemon-nolines-raw-paused 160 40 $T
one raw-live linux-daemon-nolines-raw-live 160 40 $T
one log-cr linux-daemon-nolines-log-cr 160 40 $T
export PROTO_LINES=1
# redirections, inside the pseudo-terminal
one line-keep linux-redirect-stdout 160 40 "$T >runs/linux-redirect-stdout/stdout.txt"
one line-keep linux-redirect-stderr 160 40 "$T 2>runs/linux-redirect-stderr/stderr.txt"
one line-keep linux-redirect-stdin 160 40 "$T </dev/null"
one line-keep linux-redirect-pipe 160 40 "$T | cat"
# more than 60 s with no terminal: 130 tests of 500 ms
export PROTO_TESTS=130
for route in none ticker line-keep header; do
  rm -rf runs/linux-long-$route; mkdir -p runs/linux-long-$route
  PROTO_OUT=$PWD/runs/linux-long-$route PROTO_ROUTE=$route setsid ./mill.sh $T >runs/linux-long-$route/stdout.txt 2>runs/linux-long-$route/stderr.txt </dev/null
done

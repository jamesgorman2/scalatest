#!/bin/bash
# PROTOTYPE - throwaway. Every route under a Linux pseudo-terminal. Run it in a copy of this folder in the Linux file system.
cd "$(dirname "$0")" || exit 1
export PROTO_LINES=1
T="scalatest/test a.test b.test c.test"
./mill.sh $T >/dev/null 2>&1
for r in none ticker line-keep own-line header nested log-cr raw-live raw-paused; do
  PROTO_ROUTE=$r ./linux-run.sh linux-daemon-$r 160 40 $T
  PROTO_ROUTE=$r ./linux-run.sh linux-nodaemon-$r 160 40 --no-daemon $T
done
for r in ticker line-keep log-cr raw-live; do
  PROTO_ROUTE=$r ./linux-run.sh linux-daemon-tickerfalse-$r 160 40 --ticker false $T
  PROTO_ROUTE=$r ./linux-run.sh linux-nodaemon-tickerfalse-$r 160 40 --no-daemon --ticker false $T
done
for r in line-keep header; do
  PROTO_ROUTE=$r ./linux-run.sh linux-daemon-tickertrue-$r 160 40 --ticker true $T
  PROTO_ROUTE=$r ./linux-run.sh linux-daemon-80x24-$r 80 24 $T
  # a terminal that reports no size
  PROTO_ROUTE=$r ./linux-run.sh linux-daemon-0x0-$r 0 0 $T
  PROTO_ROUTE=$r TERM=dumb ./linux-run.sh linux-daemon-dumb-$r 160 40 $T
done

#!/bin/bash
# PROTOTYPE - throwaway. Every route under ConPTY and Git Bash's MinTTY. Usage: ./run-windows.sh <python with pywinpty and pyte> <conpty|mintty|mintty-disable_pcon>
cd "$(dirname "$0")" || exit 1
py=$1 terminal=$2
export PROTO_LINES=1
T="scalatest/test a.test b.test c.test"
one() { # name, cols, rows, route, mill flags
  case $terminal in
    conpty) PROTO_ROUTE=$4 "$py" conpty-run.py "conpty-$1" "$2" "$3" "${SHELL_KIND:-cmd}" -- $5 $T ;;
    mintty) PROTO_ROUTE=$4 "$py" mintty-run.py "mintty-$1" "$2" "$3" default -- $5 $T ;;
    mintty-disable_pcon) PROTO_ROUTE=$4 "$py" mintty-run.py "nopcon-$1" "$2" "$3" disable_pcon -- $5 $T ;;
  esac
}
for r in none ticker line-keep own-line header nested log-cr raw-live raw-paused; do
  one "daemon-$r" 160 40 $r ""
  one "nodaemon-$r" 160 40 $r "--no-daemon"
done
for r in ticker line-keep log-cr raw-live; do
  one "daemon-tickerfalse-$r" 160 40 $r "--ticker false"
  one "nodaemon-tickerfalse-$r" 160 40 $r "--no-daemon --ticker false"
done
for r in line-keep header; do
  one "daemon-tickertrue-$r" 160 40 $r "--ticker true"
  one "daemon-80x24-$r" 80 24 $r ""
done

# PROTOTYPE - throwaway

Shows a counter on Mill 1.3.1's console, by each route that `mill-build/src/mill/scalatest/proto/ProgressRoute.scala` names, while the plugin's `scalatest/test` runs. `mill-build/src/` is a patched copy of `mill-plugin/plugin/src/`.

- `PROTO_ROUTE` names the route. `PROTO_LINES=1` also writes a whole line through `Task.log` each second.
- Windows: `./run-windows.sh <python with pywinpty and pyte> conpty`, or `mintty`, or `mintty-disable_pcon`.
- Linux: copy this folder into the Linux file system, then `./linux-all.sh`, `./linux-extra.sh`, `./linux-long.sh`. Analyse with `python analyse.py <run>`.
- `results/summary.txt` holds one line per run. `results/*.snapshots.txt` holds the screen every 250 ms.

The findings are in `.planning/event-stream-reporting/research/mill-1.3.1-progress-in-place.md`, on `feature/event-stream-reporting--progress-output`.

# PROTOTYPE - throwaway. Replays runs/<name>/chunks.jsonl through pyte and, every 250 ms while the command's nested
# evaluations ran, notes if the screen shows the newest progress counter (NTS#n), Mill's header and Mill's task lines.
# Then it checks the final rendering, scrollback included, for the whole lines (NTL n) and for rows left behind.
# Usage: python analyse.py <name> [--dump]
import json, re, sys
from collections import Counter
import pyte
STEP, TOL, BURST = 250, 350, 10
name = sys.argv[1]; d = f'runs/{name}'
meta = json.load(open(f'{d}/meta.json')); COLS, ROWS = meta['cols'] or 80, meta['rows'] or 24
def tsv(f):
    try: return [l.rstrip('\n').split('\t') for l in open(f'{d}/{f}', encoding='utf-8') if l.strip()]
    except FileNotFoundError: return []
chunks = [json.loads(l) for l in open(f'{d}/chunks.jsonl', encoding='utf-8')]
ticks = [(int(t), int(n)) for t, n in tsv('ticks.tsv')]
marks = {m: int(t) for t, m in tsv('markers.tsv')}
written = [l for _, l in tsv('lines.tsv')]
class Screen(pyte.HistoryScreen):
    def cursor_forward(self, count=None, *_): super().cursor_forward(count)
    def cursor_back(self, count=None, *_): super().cursor_back(count)
    def cursor_up(self, count=None, *_): super().cursor_up(count)
    def cursor_down(self, count=None, *_): super().cursor_down(count)
screen = Screen(COLS, ROWS, history=100000, ratio=0.001); stream = pyte.Stream(screen)
text = lambda line: ''.join(line[x].data for x in range(COLS)).rstrip()
display = lambda: [text(screen.buffer[y]) for y in range(ROWS)]
NTS = re.compile(r'NTS#(\d{4})'); HEADER = re.compile(r'^(NTS#\d{4}.*)?\d+/\d+\+?.*\] .*\d+s$|^\S*NTS#.*(mill|scalatest).*\d+s$'); TASK = re.compile(r'^\d+(-\d+)*\] \S.* \d+s( |$)')
start, end = marks['start'], marks['end']
counts, seen, snaps, i, T = Counter(), [], [], 0, start
while T <= end:
    while i < len(chunks) and chunks[i][0] <= T: stream.feed(chunks[i][1]); i += 1
    while 0 < i < len(chunks) and chunks[i][0] - chunks[i - 1][0] < BURST: stream.feed(chunks[i][1]); i += 1
    rows = display(); shown = [int(n) for r in rows for n in NTS.findall(r)]
    want = max([n for t, n in ticks if t <= T - TOL], default=0)
    state = 'absent' if not shown else ('current' if max(shown) >= want else 'stale')
    counts[state] += 1; counts['snapshots'] += 1
    counts['duplicate'] += len(shown) > 1
    counts['header'] += any(HEADER.search(r) for r in rows)
    counts['tasklines'] += any(TASK.search(r) for r in rows)
    snaps.append((T - start, state, rows)); T += STEP
after = {}
while i < len(chunks): stream.feed(chunks[i][1]); i += 1
rows = [text(l) for l in screen.history.top] + display()
open(f'{d}/rendered.txt', 'w', encoding='utf-8').write('\n'.join(rows).rstrip() + '\n')
intact = sum(any(l in r for r in rows) for l in written)
finals = re.compile(r'(SUCCESS|FAILED)\]')
left = sum(bool(NTS.search(r)) for r in rows)
leftheader = sum(bool(HEADER.search(r)) and not finals.search(r) and not NTS.search(r) for r in rows)
term = (tsv('terminal.tsv') or [['', '?']])[0][1]
line = (f"{name}: {meta['terminal']} {meta['cols']}x{meta['rows']} [{meta['args'].split('scalatest/test')[0].strip()}] route={meta['route']} "
        f"| current {counts['current']}/{counts['snapshots']} stale {counts['stale']} absent {counts['absent']} dup {counts['duplicate']} "
        f"| header {counts['header']} tasks {counts['tasklines']} | lines {intact}/{len(written)} | left: progress {left} header {leftheader} | {term}")
print(line)
open('runs/summary.txt', 'a', encoding='utf-8').write(line + '\n')
with open(f'{d}/snapshots.txt', 'w', encoding='utf-8') as f:
    for t, s, r in snaps: f.write(f'--- +{t} ms {s}\n' + '\n'.join(x for x in r if x) + '\n')
if '--dump' in sys.argv: t, s, r = snaps[len(snaps) * 2 // 3]; print(f'--- +{t} ms {s}\n' + '\n'.join(x for x in r if x))

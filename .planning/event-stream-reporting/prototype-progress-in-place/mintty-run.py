# PROTOTYPE - throwaway. Runs one Mill command in a hidden Git Bash MinTTY window with --log, and stamps each new run of
# bytes in the log. Usage: python mintty-run.py <name> <cols> <rows> <MSYS value or `default`> -- <mill args...>
import codecs, json, os, shutil, subprocess, sys, time
MINTTY = r'C:\Program Files\Git\usr\bin\mintty.exe'
here = os.path.dirname(os.path.abspath(__file__)); os.chdir(here)
name, cols, rows, msys = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
if msys == 'default': msys = ''
args = ' '.join(a for a in sys.argv[6:] if a)
out = os.path.join(here, 'runs', name); shutil.rmtree(out, ignore_errors=True); os.makedirs(out)
json.dump({'cols': cols, 'rows': rows, 'terminal': f'mintty MSYS={msys}', 'args': args, 'route': os.environ.get('PROTO_ROUTE')}, open(f'{out}/meta.json', 'w'))
posix = '/' + here[0].lower() + here[2:].replace('\\', '/')
log = f'{out}/mintty.log'
script = f"export PATH=/usr/bin:$PATH; cd '{posix}' && MSYS={msys} ./mill.bat {args}; echo MINTTY-EXIT=$?"
env = dict(os.environ, PROTO_OUT=out)
t0 = time.time()
subprocess.Popen([MINTTY, '-w', 'hide', '--hold', 'never', '-s', f'{cols},{rows}', '--log', log, '-e', '/usr/bin/bash', '-c', script], env=env)
sizes, last = [], 0
while time.time() - t0 < 300:
    size = os.path.getsize(log) if os.path.exists(log) else 0
    if size != last:
        sizes.append((time.time() * 1000, size)); last = size
        with open(log, 'rb') as f:
            f.seek(max(0, size - 300))
            if b'MINTTY-EXIT=' in f.read(): break
    time.sleep(0.02)
data = open(log, 'rb').read()
dec = codecs.getincrementaldecoder('utf-8')(errors='replace')
with open(f'{out}/chunks.jsonl', 'w', encoding='utf-8') as f:
    prev = 0
    for t, s in sizes: f.write(json.dumps([t, dec.decode(data[prev:s])]) + '\n'); prev = s
subprocess.run([sys.executable, 'analyse.py', name])

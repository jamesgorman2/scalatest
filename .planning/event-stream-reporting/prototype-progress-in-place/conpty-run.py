# PROTOTYPE - throwaway. Runs one Mill command under a Windows pseudo-console (ConPTY, through pywinpty) and saves each
# chunk of its output with its arrival time (epoch ms). Usage: python conpty-run.py <name> <cols> <rows> <shell> -- <mill args...>
# <shell> is `cmd`, `powershell` or `gitbash`. PROTO_* variables pass through. Needs pywinpty and pyte.
import json, os, queue, shutil, subprocess, sys, threading, time
import winpty
here = os.path.dirname(os.path.abspath(__file__)); os.chdir(here)
name, cols, rows, shell = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
args = ' '.join(a for a in sys.argv[6:] if a)
out = os.path.join(here, 'runs', name); shutil.rmtree(out, ignore_errors=True); os.makedirs(out)
env = dict(os.environ, PROTO_OUT=out)
command = {'cmd': f'cmd /c .\\mill.bat {args}',
           'powershell': f'powershell -NoProfile -Command .\\mill.bat {args}',
           'gitbash': f'C:\\PROGRA~1\\Git\\usr\\bin\\bash.exe ./gitbash.sh {args}'}[shell]
json.dump({'cols': cols, 'rows': rows, 'terminal': f'conpty/{shell}', 'args': args, 'route': env.get('PROTO_ROUTE')}, open(f'{out}/meta.json', 'w'))
proc = winpty.PtyProcess.spawn(command, cwd=here, env=env, dimensions=(rows, cols))
q = queue.Queue()
def pump():
    while True:
        try: d = proc.read(65536)
        except EOFError: q.put(None); return
        q.put((time.time() * 1000, d))
threading.Thread(target=pump, daemon=True).start()
with open(f'{out}/chunks.jsonl', 'w', encoding='utf-8') as f:
    while True:
        try: item = q.get(timeout=0.05)
        except queue.Empty: item = ''
        if item is None: break
        if item: f.write(json.dumps(item) + '\n')
        if not item and not proc.isalive() and q.empty(): break
subprocess.run([sys.executable, 'analyse.py', name])

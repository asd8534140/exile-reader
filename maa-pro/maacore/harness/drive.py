"""驅動 shadow_smoke（連結測試版 MaaCore 的 AdvisorShadow.cpp.o）跑三種情況：顧問未開、顧問不讀、正常（真的 ShadowServer）。

    python maacore/harness/drive.py <shadow_smoke 執行檔> <暫存資料夾>
"""
import os
import socket
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
EXE, TMP = sys.argv[1], sys.argv[2]
def run(port, n=2000, pad=1500):
    t0 = time.time()
    out = subprocess.run([EXE, str(port), str(n), os.path.join(TMP, 'fr'), str(pad)], capture_output=True, text=True, timeout=60).stdout.strip()
    return out + f" wall={time.time()-t0:.2f}s"
def free_port():
    s = socket.socket(); s.bind(('127.0.0.1', 0)); p = s.getsockname()[1]; s.close(); return p
# A: advisor down
print('A down     ', run(free_port()))
# B: connected, never reads (tiny recv buffer)
ls = socket.socket(); ls.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 4096); ls.bind(('127.0.0.1', 0)); ls.listen(1)
held = []
threading.Thread(target=lambda: held.append(ls.accept()), daemon=True).start()
print('B stalled  ', run(ls.getsockname()[1], 20000))
# C: real ShadowServer reading
from maapro.battle import shadow as SH
log = SH.CappedLog(tempfile.mkdtemp(), 1 << 20, 5)
hub = SH.ShadowHub(log, None)
got = []
orig = hub.handle_batch
hub.handle_batch = lambda evs: (got.extend(evs), orig(evs))
srv = SH.ShadowServer(hub); srv.start()
print('C normal   ', run(srv.port), 'received=', len(got), 'images=', sum('image' in e for e in got), 'errors=', dict(hub.errors))
print('frames on disk', sorted(os.listdir(os.path.join(TMP, 'fr'))))

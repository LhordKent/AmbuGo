from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import re
import shutil
import sys
from urllib.error import HTTPError
from urllib.request import Request, urlopen

HOST = sys.argv[2]
PORT = 8785
NAMESPACE = "demo-ambugo-tests-hardware"
ROOT = Path("tmp/ambugo-hardware")
FIRMWARE = Path("esp32/AmbuGo_Traffic_Node")


def prepare():
    target = ROOT / "LanBoardTest"
    target.mkdir(parents=True, exist_ok=True)
    for filename in ("secrets.h", "secrets.example.h"):
        shutil.copyfile(FIRMWARE / filename, target / filename)
    sketch = (FIRMWARE / "AmbuGo_Traffic_Node.ino").read_text()
    sketch = sketch.replace("= AMBUGO_DEVICE_URL;", f'= "http://{HOST}:{PORT}/devices/esp32_01";')
    sketch = sketch.replace("WiFiClientSecure secureClient;", "WiFiClient secureClient;")
    sketch = re.sub(r"^  secureClient\.set(?:Insecure|HandshakeTimeout)\(.*?\);\n", "", sketch, flags=re.M)
    assert f"http://{HOST}:{PORT}" in sketch and "WiFiClient secureClient;" in sketch
    (target / "LanBoardTest.ino").write_text(sketch)


class Relay(BaseHTTPRequestHandler):
    def handle_request(self):
        allowed = {"GET": {"command"}, "PUT": {"trafficSignal", "actualLedState", "status", "lastUpdate"}}
        field = self.path.removeprefix("/devices/esp32_01/").removesuffix(".json")
        if field not in allowed[self.command]:
            self.send_error(404)
            return
        if self.command == "GET" and (ROOT / "fail-next-read").exists():
            self.send_error(503)
            return
        length = int(self.headers.get("Content-Length", "0"))
        if length > 1024:
            self.send_error(413)
            return
        body = self.rfile.read(length) if length else None
        request = Request(f"http://127.0.0.1:9000{self.path}?ns={NAMESPACE}", data=body,
                          headers={"Content-Type": "application/json"}, method=self.command)
        try:
            with urlopen(request, timeout=4) as response:
                status, result = response.status, response.read()
        except HTTPError as error:
            status, result = error.code, error.read()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(result)))
        self.end_headers()
        self.wfile.write(result)

    do_GET = do_PUT = handle_request


if sys.argv[1] == "prepare":
    prepare()
elif sys.argv[1] == "serve":
    ThreadingHTTPServer((HOST, PORT), Relay).serve_forever()
else:
    raise SystemExit("Usage: lan_test.py {prepare|serve} PC_LAN_IP")

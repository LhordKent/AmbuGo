import json
from pathlib import Path
import sys
import time
from urllib.request import Request, urlopen

directory = Path("tmp/ambugo-hardware")
fault = directory / "fail-next-read"
namespace = "demo-ambugo-tests-hardware"


def firebase(path, method="GET", value=None):
    data = None if value is None else json.dumps(value).encode()
    request = Request(f"http://127.0.0.1:9000{path}.json?ns={namespace}",
                      data=data, method=method, headers={
                          "Authorization": "Bearer owner", "Content-Type": "application/json"
                      })
    with urlopen(request, timeout=5) as result:
        return json.load(result)


device = "/devices/esp32_01"


def command(value):
    firebase(device + "/command", "PUT", value)


def wait_for(label, predicate, seconds=15):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        status = firebase(device) or {}
        if predicate(status):
            print("PASS", label, flush=True)
            return status
        time.sleep(0.1)
    raise RuntimeError(f"Timed out: {label}")


def state(color):
    return lambda result: result.get("trafficSignal", "").startswith(color) and (
        result.get("actualLedState") is (color == "GREEN")
    )


def green_cycle():
    command("OFF")
    time.sleep(2.2)
    command("ON")
    wait_for("board reports yellow after ON", state("YELLOW"))
    yellow_at = time.monotonic()
    wait_for("board reports green and active output", state("GREEN"))
    measured = round((time.monotonic() - yellow_at) * 1000)
    assert measured >= 2350, f"Yellow interval unexpectedly short: {measured} ms"
    print(f"PASS yellow held for approximately {measured} ms", flush=True)


if sys.argv[1] == "seed":
    firebase("/.settings/rules", "PUT", json.loads(Path("database.rules.json").read_text()))
    firebase(device, "DELETE")
    command("ON")
elif sys.argv[1] == "verify":
    try:
        starting = wait_for("Wi-Fi connection, live heartbeat, and stale ON stays red",
                            lambda status: state("RED")(status) and status.get("status") == "online"
                            and status.get("lastUpdate", 0) > 0, seconds=50)
        assert starting["command"] == "ON"
        wait_for("board heartbeat refreshes",
                 lambda status: status.get("lastUpdate", 0) > starting["lastUpdate"], seconds=22)
        green_cycle()
        command("OFF")
        wait_for("OFF clears priority and reports red", state("RED"))
        green_cycle()
        fault.touch()
        time.sleep(3)
        fault.unlink()
        wait_for("failed poll clears green and recovered board rejects stale ON", state("RED"))
        green_cycle()
        command("OFF")
        wait_for("fresh request after reconnect clears back to red", state("RED"))
    finally:
        fault.unlink(missing_ok=True)
        command("OFF")
else:
    raise SystemExit("Usage: verify_lan.py {seed|verify}")

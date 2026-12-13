#!/usr/bin/env python3
"""Stateful Yeelight LAN stub for local development and emulator smoke tests.

The app talks Yeelight JSON-RPC over TCP (default port 55443). This stub
accepts any number of sequential connections, tolerates the client's 1.5 s
settle (it simply waits for the command line), prints every command it
receives, keeps power/bright/ct in memory and replies exactly like a bulb.

Usage:
    python3 tools/yeelight_stub.py [port]

Default bind is 0.0.0.0:55443. From the Android emulator the host is reached
at 10.0.2.2, so configure the app with host 10.0.2.2 and port 55443.

Safety: never point the app at a real bulb while developing; this stub is the
only test target.
"""

import json
import socketserver
import sys
import threading
import time

DEFAULT_PORT = 55443

_lock = threading.Lock()
_state = {
    "power": "off",
    "bright": 60,
    "ct": 3200,
}


def _clamp(value, low, high):
    return max(low, min(high, value))


def process_command(message):
    """Mutates [state] and returns the JSON reply object."""
    request_id = message.get("id", 1)
    method = message.get("method", "")
    params = message.get("params") or []

    if method == "get_prop":
        with _lock:
            result = [str(_state.get(prop, "")) for prop in params]
        return {"id": request_id, "result": result}

    if method == "set_power":
        if not params:
            return _error(request_id, "set_power needs a state")
        with _lock:
            _state["power"] = "on" if str(params[0]).lower() == "on" else "off"
        return {"id": request_id, "result": ["ok"]}

    if method == "set_bright":
        try:
            bright = _clamp(int(params[0]), 1, 100)
        except (IndexError, TypeError, ValueError):
            return _error(request_id, "invalid brightness")
        with _lock:
            _state["bright"] = bright
        return {"id": request_id, "result": ["ok"]}

    if method == "set_ct_abx":
        try:
            ct = _clamp(int(params[0]), 1700, 6500)
        except (IndexError, TypeError, ValueError):
            return _error(request_id, "invalid colour temperature")
        with _lock:
            _state["ct"] = ct
        return {"id": request_id, "result": ["ok"]}

    if method == "set_scene":
        if params and params[0] == "ct" and len(params) >= 3:
            try:
                ct = _clamp(int(params[1]), 1700, 6500)
                bright = _clamp(int(params[2]), 1, 100)
            except (TypeError, ValueError):
                return _error(request_id, "invalid set_scene ct params")
            with _lock:
                _state["ct"] = ct
                _state["bright"] = bright
                _state["power"] = "on"
            return {"id": request_id, "result": ["ok"]}
        return _error(request_id, "stub only implements set_scene \"ct\"")

    return _error(request_id, "unsupported method: %s" % method)


def _error(request_id, message):
    return {"id": request_id, "error": {"code": -1, "message": message}}


class StubHandler(socketserver.StreamRequestHandler):
    def handle(self):
        peer = "%s:%s" % self.client_address
        while True:
            line = self.rfile.readline()
            if not line:
                return
            line = line.strip()
            if not line:
                continue
            try:
                message = json.loads(line.decode("utf-8"))
            except (UnicodeDecodeError, ValueError):
                print("[%s] %s invalid JSON: %r" % (_now(), peer, line), flush=True)
                continue
            print("[%s] %s %s" % (_now(), peer, json.dumps(message, separators=(",", ":"))), flush=True)
            reply = process_command(message)
            self.wfile.write((json.dumps(reply, separators=(",", ":")) + "\r\n").encode("utf-8"))
            self.wfile.flush()


class StubServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def _now():
    return time.strftime("%H:%M:%S")


def main(argv):
    port = DEFAULT_PORT
    if len(argv) > 1:
        try:
            port = int(argv[1])
        except ValueError:
            print("port must be a number", file=sys.stderr)
            return 2
    server = StubServer(("0.0.0.0", port), StubHandler)
    print("Yeelight stub listening on 0.0.0.0:%d" % port, flush=True)
    print("Initial state: power=%s bright=%d ct=%d" % (_state["power"], _state["bright"], _state["ct"]), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("Stub stopped.", flush=True)
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))

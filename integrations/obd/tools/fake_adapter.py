"""An OBD adapter with Wi-Fi and a car behind it, both invented, for trying the app without either.

    python fake_adapter.py [--port 35000] [--fault] [--off]

In the emulator the address is 10.0.2.2. With --fault the engine's fault light is on, with --off the ignition is off.
While it runs, typing `fault`, `off` or `on` changes that.
"""
import argparse
import math
import socketserver
import sys
import threading
import time

arguments = argparse.ArgumentParser()
arguments.add_argument("--port", type=int, default=35000)
arguments.add_argument("--fault", action="store_true")
arguments.add_argument("--off", action="store_true")
car = arguments.parse_args()
start = time.time()


def word(v):
    return [int(v) >> 8 & 255, int(v) & 255]


def values():
    t = time.time() - start
    kmh = max(0.0, 60 + 50 * math.sin(t / 9))
    return {
        0x01: [0x82 if car.fault else 0, 7, 0x65, 4], 0x04: [int(90 + 40 * math.sin(t / 5))], 0x05: [0x7F], 0x0B: [int(60 + 35 * math.sin(t / 5))],
        0x0C: word(4 * (800 + kmh * 25)), 0x0D: [int(kmh)], 0x0F: [0x46], 0x10: word(1450), 0x11: [70], 0x1F: word(t), 0x2F: [0x99],
        0x33: [101], 0x42: word(14120), 0x46: [0x2F], 0x5E: word(20 * (1 + kmh / 12)), 0xA6: [0, 12, 217, 154],
    }


def bitmap(block, known):
    bits = 0
    for pid in known:
        if block < pid <= block + 32:
            bits |= 1 << (block + 32 - pid)
    if any(pid > block + 32 for pid in known):
        bits |= 1
    return list(bits.to_bytes(4, "big"))


def answer(command, session):
    if command == "ATZ":
        session["echo"] = True
        return "\r\rELM327 v1.5"
    if command.startswith("AT"):
        if command == "ATE0":
            session["echo"] = False
        return "OK"
    time.sleep(0.05)
    if car.off:
        time.sleep(1)
        return "SEARCHING...\rUNABLE TO CONNECT" if command == "0100" else "NO DATA"
    if command == "03":
        return "43 02 03 01 04 20" if car.fault else "43 00"
    now = values()
    if len(command) == 4 and command.startswith("01"):
        pid = int(command[2:], 16)
        if pid % 32 == 0:
            return ("SEARCHING...\r" if pid == 0 else "") + " ".join("%02X" % b for b in [0x41, pid] + bitmap(pid, now))
        if pid in now:
            return " ".join("%02X" % b for b in [0x41, pid] + now[pid])
        return "NO DATA"
    return "?"


class Adapter(socketserver.BaseRequestHandler):
    def handle(self):
        print("connected", flush=True)
        session, line, count, since = {"echo": True}, b"", 0, time.time()
        while True:
            try:
                data = self.request.recv(256)
            except OSError:
                break
            if not data:
                break
            line += data
            while b"\r" in line:
                command, line = line.split(b"\r", 1)
                text = command.decode("ascii", "replace").strip().upper()
                echo = text + "\r" if session["echo"] else ""
                self.request.sendall((echo + answer(text, session) + "\r\r>").encode())
                count += 1
                if text.startswith("AT") or text[2:] in ("00", "20", "40", "60", "80", "A0"):
                    print(text, flush=True)
                if time.time() - since > 10:
                    print("%.1f questions a second" % (count / (time.time() - since)), flush=True)
                    count, since = 0, time.time()
        print("disconnected", flush=True)


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def listen():
    for line in sys.stdin:
        word_typed = line.strip()
        if word_typed == "fault":
            car.fault = not car.fault
        elif word_typed in ("off", "on"):
            car.off = word_typed == "off"


threading.Thread(target=listen, daemon=True).start()
Server(("127.0.0.1", car.port), Adapter).serve_forever()

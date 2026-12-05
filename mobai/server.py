"""TCP-сервер ИИ для моста Godot <-> Termux (только 127.0.0.1).

Протокол (JSON, по строке на запрос):
  запрос:  {"obs": [48 чисел], "mode": "greedy"}
  ответ:   {"action": <int>, "name": "<название действия>"}

Запуск в Termux:  python -m mobai.server --model models/policy_dqn.json
"""
import argparse
import json
import socket

import numpy as np

from .features import N_ACTIONS, OBS_DIM
from .sim.actions import ACTION_NAMES_RU


def serve(model_path="models/policy_dqn.json", host="127.0.0.1", port=8765):
    from .runtime import Policy

    policy = Policy(model_path)
    print(f"[ИИ-сервер] Модель: {model_path} ({policy.kind})")
    print(f"[ИИ-сервер] Слушаю {host}:{port} (только локальный интерфейс)")

    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((host, port))
    srv.listen(2)
    while True:
        conn, addr = srv.accept()
        if addr[0] not in ("127.0.0.1", "::1"):
            conn.close()
            continue
        with conn:
            buf = b""
            while True:
                data = conn.recv(65536)
                if not data:
                    break
                buf += data
                while b"\n" in buf:
                    line, buf = buf.split(b"\n", 1)
                    if not line.strip():
                        continue
                    try:
                        req = json.loads(line.decode("utf-8"))
                        obs = np.asarray(req.get("obs", []), dtype=np.float32)
                        if obs.size != OBS_DIM:
                            raise ValueError(f"ожидалось {OBS_DIM} значений")
                        action = policy.act(obs, greedy=req.get("mode",
                                                                "greedy") == "greedy")
                        resp = {"action": int(action),
                                "name": ACTION_NAMES_RU[int(action)]}
                    except Exception as exc:
                        resp = {"error": str(exc)}
                    conn.sendall((json.dumps(resp) + "\n").encode("utf-8"))


def main():
    ap = argparse.ArgumentParser(description="ИИ-сервер (локальный TCP)")
    ap.add_argument("--model", default="models/policy_dqn.json")
    ap.add_argument("--port", type=int, default=8765)
    args = ap.parse_args()
    serve(args.model, port=args.port)


if __name__ == "__main__":
    main()

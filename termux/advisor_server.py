#!/usr/bin/env python3
"""Советник MOBA AI: локальный сервер для Android-анализатора (127.0.0.1:8766).

Принимает состояние экрана (JSON от Analyzer-приложения), возвращает
текстовую подсказку. НИКАКОГО управления игрой — только советы.
"""
import argparse
import json
import socket


def make_hint(state):
    try:
        hp = float(state.get("self_hp", 1.0))
        enemies_near = int(state.get("enemy_heroes", 0))
        allies_near = int(state.get("ally_heroes", 0))
        on_map = state.get("enemies_on_minimap", []) or []
        visible_enemies = len(on_map)
    except (TypeError, ValueError):
        return {"hint": "Не удалось разобрать кадр", "severity": 1}

    if hp < 0.30:
        return {"hint": "ОПАСНО: HP < 30% — отступай к базе и лечись!", "severity": 2}
    if enemies_near >= 2 and allies_near < enemies_near:
        return {"hint": "Вас меньше: отойди под башню, не драку принимай", "severity": 2}
    if enemies_near == 1 and hp > 0.65:
        return {"hint": "1 противник рядом — можно прессинговать", "severity": 0}
    if enemies_near == 0 and visible_enemies == 0 and hp > 0.55:
        return {"hint": "Врагов не видно: фарми крипов и пуш башню", "severity": 0}
    if visible_enemies >= 3:
        return {"hint": "Враги сгруппировались — не подходи, играй от своей команды", "severity": 1}
    if hp < 0.55:
        return {"hint": "HP средний: играй осторожно, держись за крипами", "severity": 1}
    return {"hint": "Играй ровно: ласт-хит крипов, следи за миникартой", "severity": 0}


class Advisor:
    def __init__(self, host="127.0.0.1", port=8766):
        self.host = host
        self.port = port

    def serve_forever(self):
        srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind((self.host, self.port))
        srv.listen(4)
        print(f"[советник] Слушаю {self.host}:{self.port} (только локально)")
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
                            state = json.loads(line.decode("utf-8"))
                            resp = make_hint(state)
                        except Exception as exc:
                            resp = {"error": str(exc)}
                        conn.sendall((json.dumps(resp, ensure_ascii=False) + "\n").encode("utf-8"))
                    break


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description="Советник MOBA AI (локальный TCP)")
    ap.add_argument("--port", type=int, default=8766)
    args = ap.parse_args()
    Advisor(port=args.port).serve_forever()

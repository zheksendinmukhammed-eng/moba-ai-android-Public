"""Загрузка общих правил симуляции (config/game_rules.json)."""
import json
import os
from pathlib import Path

_ROOT = Path(__file__).resolve().parent.parent
CONFIG_PATH = _ROOT / "config" / "game_rules.json"


def load_rules(path=None):
    path = path or CONFIG_PATH
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


RULES = load_rules()

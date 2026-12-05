#!/data/data/com.termux/files/usr/bin/bash
# ИИ-сервер для Godot-симуляции: слушает 127.0.0.1:8765, управляет героем в СВОЕЙ игре.
cd "$(dirname "$0")/.."
MODEL="${1:-models/policy_dqn.json}"
[ -f "$MODEL" ] || MODEL=models/policy_bc.json
echo "Запуск ИИ-сервера с моделью: $MODEL"
python -m mobai.server --model "$MODEL" --port 8765

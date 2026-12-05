#!/data/data/com.termux/files/usr/bin/bash
# Советник для Android-анализатора: слушает 127.0.0.1:8766, отдаёт подсказки.
cd "$(dirname "$0")/.."
python termux/advisor_server.py --port 8766

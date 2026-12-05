#!/data/data/com.termux/files/usr/bin/bash
# Установка окружения MOBA AI в Termux. Запуск: bash termux/setup.sh
set -e
echo "[1/4] Обновление пакетов..."
pkg update -y && pkg upgrade -y
echo "[2/4] Установка Python и git..."
pkg install -y python git clang libjpeg-turbo libpng
echo "[3/4] Python-зависимости..."
pip install --upgrade pip
pip install numpy pytest
# tflite-runtime ставится, если есть под вашу архитектуру:
pip install tflite-runtime || echo "tflite-runtime недоступен — ИИ будет работать через NumPy"
# OpenCV нужен только для отдельного анализа изображений в Termux (тяжёлый):
pip install opencv-python-headless || echo "opencv пропущен (не обязателен)"
echo "[4/4] Проверка тестов..."
cd "$(dirname "$0")/.."
python -m pytest tests/ -q || true
echo "Готово! Запуск ИИ-сервера: bash termux/run_ai.sh"
echo "Запуск советника для Android-анализатора: bash termux/run_advisor.sh"

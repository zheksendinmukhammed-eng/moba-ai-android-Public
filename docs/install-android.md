# Установка и запуск на Android

## Вариант A. Полная система на телефоне (Termux + Godot)

### 1. Termux
1. Установите [Termux](https://f-droid.org/packages/com.termux/) (F-Droid-версия).
2. В Termux:
```bash
pkg update -y
pkg install git python -y
git clone https://github.com/<ваш-логин>/moba-ai-android.git
cd moba-ai-android
bash termux/setup.sh          # numpy, pytest, tflite-runtime
```

### 2. Запуск ИИ-сервера (управляет героем в СВОЕЙ симуляции)
```bash
bash termux/run_ai.sh         # сервер на 127.0.0.1:8765
```
Если модели нет — обучите прямо в Termux (медленно, но работает):
```bash
python -m mobai.bc --episodes 20 --quick
python -m mobai.dqn --episodes 60 --quick
```

### 3. Godot-симуляция
- Вариант 1 (ПК): установите Godot 4.x с godotengine.org, откройте каталог
  `godot/`, нажмите F5. Управление мышью (эмуляция тача включена).
- Вариант 2 (телефон): соберите APK в Godot (Android export templates),
  либо просто запустите сцену на ПК и подключитесь к Termux-серверу:
  в игре нажмите «ИИ из: Termux» → «ИИ: ВКЛ». Богот сам подключится к
  127.0.0.1:8765, если оба приложения работают на одном устройстве
  (для этого запустите Godot-сборку на том же телефоне, где Termux).

### 4. Анализатор экрана (по желанию)
1. Скачайте APK из GitHub Actions (вкладка **Actions** → последний запуск →
   артефакт **MOBA-AI-APK-debug**) или соберите сами: `gradle assembleDebug`.
2. Установите, откройте, нажмите «Разрешить запись экрана» → «Запустить анализ».
3. В Termux запустите советник: `bash termux/run_advisor.sh` (порт 8766).
4. Подсказки появятся поверх экрана во время игры. **Приложение ничего
   не нажимает** — это только чтение экрана и текстовые советы.

## Вариант B. Только обучение на ПК
```bash
pip install -r requirements.txt
python -m pytest tests/ -q          # проверка
python -m mobai.bc --episodes 60 --epochs 10
python -m mobai.dqn --episodes 300   # сильная политика (час на CPU)
python -m mobai.export_tflite --model models/policy_dqn.json
```

## Сборка APK анализатора вручную
Требуется JDK 17 и Android SDK:
```bash
gradle -p android assembleDebug
# результат: android/app/build/outputs/apk/debug/app-debug.apk
```

## Решение проблем
| Проблема | Решение |
|---|---|
| Godot не подключается к серверу | Убедитесь, что Termux-сервер запущен и модель существует; проверьте порт 8765 |
| `tflite-runtime` не ставится в Termux | Не страшно: модель `.json` работает через NumPy |
| OpenCV-анализ находит 0 врагов | Калибруйте HSV-пороги в `Detector.kt` под вашу цветовую схему/тему игры |
| APK не собирается в CI | Проверьте вкладку Actions — там полный лог сборки Gradle |

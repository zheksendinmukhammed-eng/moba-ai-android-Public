"""MOBA AI Android — универсальный игровой ИИ для MOBA-симуляции.

Пакет включает: быструю симуляцию MOBA (mobai.sim), кодирование наблюдений,
эксперт-бота, имитационное обучение (BC), обучение с подкреплением (DQN),
экспорт в TensorFlow Lite и TCP-сервер для моста с Godot/Termux.
"""
__version__ = "1.0.0"

ROLE_NAMES = ["tank", "mage", "marksman", "assassin", "support"]
ROLE_RU = {
    "tank": "Танк",
    "mage": "Маг",
    "marksman": "Стрелок",
    "assassin": "Убийца",
    "support": "Поддержка",
}

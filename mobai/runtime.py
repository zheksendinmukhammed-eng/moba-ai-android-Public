"""Инференс обученной политики: NumPy-модель (JSON) или TFLite.

TFLite используется, если модель экспортирована (mobai/export_tflite.py)
и установлен tflite-runtime; иначе работает NumPy-инференс.
"""
import numpy as np

from .features import N_ACTIONS, OBS_DIM
from .nn import MLP


class Policy:
    """Единый интерфейс к модели для Termux-сервера и Godot-моста."""

    def __init__(self, path):
        self.path = path
        self.kind = None
        self.net = None
        self.interpreter = None
        if path.endswith(".tflite"):
            self._load_tflite(path)
        else:
            self.net = MLP.load(path)
            self.kind = "numpy"
            assert self.net.sizes[0] == OBS_DIM, "неожиданная размерность входа"

    def _load_tflite(self, path):
        try:
            from tflite_runtime.interpreter import Interpreter
        except ImportError:
            from tensorflow.lite import Interpreter
        self.interpreter = Interpreter(model_path=path)
        self.interpreter.allocate_tensors()
        self.kind = "tflite"

    def act(self, obs, greedy=True):
        obs = np.asarray(obs, dtype=np.float32).reshape(1, OBS_DIM)
        if self.kind == "tflite":
            inp = self.interpreter.get_input_details()[0]
            out = self.interpreter.get_output_details()[0]
            self.interpreter.set_tensor(inp["index"], obs)
            self.interpreter.invoke()
            q = self.interpreter.get_tensor(out["index"])[0]
            return int(np.argmax(q)) if greedy else int(np.argmax(q))
        p = self.net.predict_proba(obs)[0]
        return int(np.argmax(p)) if greedy else int(np.random.choice(N_ACTIONS, p=p))

    @staticmethod
    def load(path):
        return Policy(path)

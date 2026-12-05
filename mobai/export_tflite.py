"""Экспорт NumPy-модели (JSON) в TensorFlow Lite.

Требует TensorFlow (только на этапе экспорта; инференс на телефоне
идёт через tflite-runtime). Если TensorFlow не установлен — модель
остаётся в JSON-формате и работает через mobai.runtime (NumPy).
"""
import argparse

from .nn import MLP


def export_tflite(model_path, out_path):
    try:
        import numpy as np
        import tensorflow as tf
    except ImportError:
        print("TensorFlow не установлен. Установите: pip install tensorflow")
        print("Модель продолжает работать в JSON-формате через mobai.runtime.")
        return False

    net = MLP.load(model_path)
    inputs = [tf.keras.Input(shape=(net.sizes[0],), dtype=tf.float32)]
    x = inputs[0]
    for i in range(len(net.W) - 1):
        x = tf.keras.layers.Dense(net.sizes[i + 1], activation="relu")(x)
    outputs = tf.keras.layers.Dense(net.sizes[-1], activation="linear")(x)
    keras_model = tf.keras.Model(inputs=inputs, outputs=outputs)
    keras_model.compile(optimizer="adam", loss="mse")

    weights = []
    for i in range(len(net.W)):
        weights.append([np.asarray(net.W[i]), np.asarray(net.b[i])])
    keras_model.set_weights([w for pair in weights for w in pair])

    converter = tf.lite.TFLiteConverter.from_keras_model(keras_model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite_model = converter.convert()
    with open(out_path, "wb") as f:
        f.write(tflite_model)
    print(f"[TFLite] Экспортировано: {out_path} ({len(tflite_model) / 1024:.1f} КБ)")
    return True


def main():
    ap = argparse.ArgumentParser(description="Экспорт модели в TFLite")
    ap.add_argument("--model", default="models/policy_dqn.json")
    ap.add_argument("--out", default=None)
    args = ap.parse_args()
    out = args.out or args.model.rsplit(".", 1)[0] + ".tflite"
    export_tflite(args.model, out)


if __name__ == "__main__":
    main()

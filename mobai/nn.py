"""Компактный MLP на NumPy: прямой проход, backprop, Adam, сохранение в JSON.

Используется и для имитационного обучения (классификация действий),
и для DQN (регрессия Q-значений). Работает даже без TensorFlow —
это позволяет обучать и запускать ИИ прямо в Termux на телефоне.
"""
import json

import numpy as np


def _he(sizes, rng):
    weights, biases = [], []
    for i in range(len(sizes) - 1):
        w = rng.normal(0.0, np.sqrt(2.0 / sizes[i]), size=(sizes[i], sizes[i + 1]))
        weights.append(w.astype(np.float32))
        biases.append(np.zeros(sizes[i + 1], dtype=np.float32))
    return weights, biases


class MLP:
    def __init__(self, sizes, seed=0, lr=1e-3):
        self.sizes = list(sizes)
        rng = np.random.default_rng(seed)
        self.W, self.b = _he(sizes, rng)
        self.lr = lr
        self.t = 0
        self.mW = [np.zeros_like(w) for w in self.W]
        self.vW = [np.zeros_like(w) for w in self.W]
        self.mB = [np.zeros_like(b) for b in self.b]
        self.vB = [np.zeros_like(b) for b in self.b]
        self.beta1, self.beta2, self.eps = 0.9, 0.999, 1e-8

    # ------------------------------------------------------------- forward
    def forward(self, X):
        activations = [X]
        A = X
        n_layers = len(self.W)
        for i in range(n_layers):
            Z = A @ self.W[i] + self.b[i]
            if i < n_layers - 1:
                A = np.maximum(Z, 0.0)
            else:
                A = Z
            activations.append(A)
        return activations

    def predict(self, X):
        return self.forward(np.atleast_2d(X))[-1]

    def predict_proba(self, X):
        logits = self.predict(X)
        z = logits - logits.max(axis=1, keepdims=True)
        e = np.exp(z)
        return e / e.sum(axis=1, keepdims=True)

    def act(self, obs, greedy=True):
        p = self.predict_proba(np.atleast_2d(obs))[0]
        if greedy:
            return int(np.argmax(p))
        return int(np.random.default_rng().choice(len(p), p=p))

    # ------------------------------------------------------------- backprop
    def _backward(self, activations, delta):
        grads_W = [None] * len(self.W)
        grads_B = [None] * len(self.b)
        d = delta
        for i in range(len(self.W) - 1, -1, -1):
            grads_W[i] = activations[i].T @ d / d.shape[0]
            grads_B[i] = d.mean(axis=0)
            if i > 0:
                d = (d @ self.W[i].T) * (activations[i] > 0)
        return grads_W, grads_B

    def _adam_step(self, grads_W, grads_B):
        self.t += 1
        b1, b2 = self.beta1, self.beta2
        for i in range(len(self.W)):
            for params, grads, m, v in ((self.W, grads_W, self.mW, self.vW),
                                        (self.b, grads_B, self.mB, self.vB)):
                m[i] = b1 * m[i] + (1 - b1) * grads[i]
                v[i] = b2 * v[i] + (1 - b2) * (grads[i] ** 2)
                m_hat = m[i] / (1 - b1 ** self.t)
                v_hat = v[i] / (1 - b2 ** self.t)
                params[i] -= self.lr * m_hat / (np.sqrt(v_hat) + self.eps)

    def train_batch(self, X, Y, kind="ce"):
        """Один шаг на мини-батче. kind: 'ce' (классификация) или 'mse'."""
        X = np.atleast_2d(X)
        Y = np.atleast_2d(Y)
        activations = self.forward(X)
        out = activations[-1]
        if kind == "ce":
            z = out - out.max(axis=1, keepdims=True)
            e = np.exp(z)
            p = e / e.sum(axis=1, keepdims=True)
            delta = (p - Y) / X.shape[0]
            loss = -np.mean(np.sum(Y * np.log(p + 1e-9), axis=1))
        else:
            delta = 2.0 * (out - Y) / Y.size
            loss = float(np.mean((out - Y) ** 2))
        grads_W, grads_B = self._backward(activations, delta)
        self._adam_step(grads_W, grads_B)
        return float(loss)

    # ------------------------------------------------------------- сериализация
    def save(self, path):
        data = {
            "format": "mobai-mlp-v1",
            "sizes": self.sizes,
            "W": [w.tolist() for w in self.W],
            "b": [b.tolist() for b in self.b],
        }
        with open(path, "w", encoding="utf-8") as f:
            json.dump(data, f)

    @classmethod
    def load(cls, path):
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)
        net = cls(data["sizes"])
        net.W = [np.asarray(w, dtype=np.float32) for w in data["W"]]
        net.b = [np.asarray(b, dtype=np.float32) for b in data["b"]]
        return net

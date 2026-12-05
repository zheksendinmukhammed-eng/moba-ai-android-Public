import numpy as np

from mobai.nn import MLP


def test_mlp_learns_xor():
    X = np.asarray([[0, 0], [0, 1], [1, 0], [1, 1]], dtype=np.float32)
    Y = np.eye(2, dtype=np.float32)[[0, 1, 1, 0]]
    net = MLP([2, 16, 2], seed=0, lr=0.02)
    for _ in range(400):
        net.train_batch(X, Y, kind="ce")
    pred = net.predict_proba(X).argmax(axis=1)
    assert (pred == [0, 1, 1, 0]).all()


def test_mlp_save_load_roundtrip():
    net = MLP([4, 8, 3], seed=1)
    net.save("/tmp/test_model.json")
    loaded = MLP.load("/tmp/test_model.json")
    X = np.random.default_rng(0).normal(size=(5, 4)).astype(np.float32)
    assert np.allclose(net.predict(X), loaded.predict(X), atol=1e-5)


def test_mse_training_reduces_loss():
    rng = np.random.default_rng(2)
    X = rng.normal(size=(64, 6)).astype(np.float32)
    Y = (X.sum(axis=1, keepdims=True) ** 2).astype(np.float32)
    net = MLP([6, 32, 1], seed=2, lr=5e-3)
    first = net.train_batch(X, Y, kind="mse")
    for _ in range(200):
        last = net.train_batch(X, Y, kind="mse")
    assert last < first

import numpy as np

from mobai.dqn import ReplayBuffer, q_targets, train_dqn
from mobai.features import OBS_DIM, N_ACTIONS


def test_replay_buffer_roundtrip():
    buf = ReplayBuffer(10)
    for i in range(12):
        buf.push(np.zeros(OBS_DIM, dtype=np.float32), i % N_ACTIONS, 1.0,
                 np.ones(OBS_DIM, dtype=np.float32), False)
    assert buf.size == 10
    obs, act, rew, nxt, done = buf.sample(4, np.random.default_rng(0))
    assert obs.shape == (4, OBS_DIM) and act.shape == (4,)


def test_short_dqn_training_runs():
    net, history = train_dqn(episodes=2, episode_ticks=120, start_steps=50,
                             log_every=1)
    assert len(history) == 2


def test_q_targets_shape():
    from mobai.nn import MLP
    online = MLP([OBS_DIM, 32, N_ACTIONS], seed=0)
    target = MLP([OBS_DIM, 32, N_ACTIONS], seed=1)
    obs = np.random.default_rng(0).normal(size=(8, OBS_DIM)).astype(np.float32)
    batch = (obs,
             np.random.default_rng(1).integers(0, N_ACTIONS, 8),
             np.ones(8, dtype=np.float32),
             obs.copy(),
             np.zeros(8, dtype=np.float32))
    y = q_targets(batch, online, target, gamma=0.99)
    assert y.shape == (8, N_ACTIONS)

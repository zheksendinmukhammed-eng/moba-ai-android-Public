import numpy as np

from mobai.features import OBS_DIM, encode
from mobai.sim import Game
from mobai.bot import expert_action


def test_obs_shape_and_finite():
    g = Game(seed=3, heroes_per_team=3)
    for _ in range(50):
        obs = encode(g, g.ai_hero)
        g.step(expert_action(g, g.ai_hero))
        g.pop_reward()
    assert obs.shape == (OBS_DIM,)
    assert np.all(np.isfinite(obs))
    assert obs.min() >= -1.1 and obs.max() <= 2.0


def test_role_onehot():
    g = Game(seed=3, heroes_per_team=3)
    for role_idx, hero in enumerate(g.heroes[:5]):
        obs = encode(g, hero)
        onehot = obs[39:44]
        assert onehot.argmax() == role_idx
        assert abs(onehot.sum() - 1.0) < 1e-6


def test_obs_detects_enemy_nearby():
    g = Game(seed=3, heroes_per_team=3)
    h = g.ai_hero
    enemy = next(x for x in g.heroes if x.team != h.team)
    enemy.pos = (h.pos[0] + 2.0, h.pos[1] + 2.0)
    obs = encode(g, h)
    assert obs[7] == 1.0

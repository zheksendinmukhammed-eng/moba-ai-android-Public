import numpy as np

from mobai.sim import Game
from mobai.bot import expert_action
from mobai.sim.entities import Tower, dist


def test_game_runs_full_episode():
    g = Game(seed=42, heroes_per_team=3)
    steps = 0
    while not g.done and steps < 3000:
        g.step(expert_action(g, g.ai_hero))
        r = g.pop_reward()
        assert np.isfinite(r)
        steps += 1
    assert g.done
    assert steps >= 900


def test_hero_progresses():
    g = Game(seed=1, heroes_per_team=3)
    h = g.ai_hero
    while not g.done:
        g.step(expert_action(g, h))
        g.pop_reward()
    assert h.level >= 2
    assert h.gold >= 100


def test_minions_die_and_award_xp():
    g = Game(seed=5, heroes_per_team=3)
    h = g.ai_hero
    max_minions = 0
    while not g.done:
        g.step(expert_action(g, h))
        g.pop_reward()
        max_minions = max(max_minions, len(g.minions))
    assert max_minions > 10
    assert h.xp >= 0 and h.level >= 2


def test_base_destruction_ends_game():
    g = Game(seed=7, heroes_per_team=3)
    red_base = next(t for t in g.towers if t.is_base and t.team == "red")
    red_base.hp = 10.0
    hero = g.ai_hero
    hero.pos = (red_base.pos[0] - 1.5, red_base.pos[1] + 1.5)
    steps = 0
    while not g.done and steps < 100:
        g.step(11)
        g.pop_reward()
        steps += 1
    assert g.done
    assert g.winner == "blue"


def test_hero_respawn():
    g = Game(seed=9, heroes_per_team=3)
    h = g.ai_hero
    h.hp = -5
    g._check_deaths()
    assert not h.alive
    for _ in range(h.respawn_left + 1):
        g._hero_housekeeping(h)
    assert h.alive
    assert h.hp == h.max_hp

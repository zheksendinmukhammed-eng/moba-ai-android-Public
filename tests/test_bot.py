from mobai.sim import Game
from mobai.bot import expert_action
from mobai.sim.actions import N_ACTIONS, is_valid


def test_expert_returns_valid_actions():
    g = Game(seed=11, heroes_per_team=3)
    for _ in range(200):
        a = expert_action(g, g.ai_hero)
        assert isinstance(a, int) and 0 <= a < N_ACTIONS
        g.step(a)
        g.pop_reward()


def test_low_hp_triggers_retreat():
    g = Game(seed=11, heroes_per_team=3)
    h = g.ai_hero
    h.hp = h.max_hp * 0.1
    enemy = next(x for x in g.heroes if x.team != h.team)
    enemy.pos = (h.pos[0] + 1.0, h.pos[1])
    assert expert_action(g, h) == 12


def test_recall_when_unsafe_and_far():
    g = Game(seed=11, heroes_per_team=3)
    h = g.ai_hero
    h.hp = h.max_hp * 0.35
    h.pos = (50.0, 50.0)
    enemy = next(x for x in g.heroes if x.team != h.team)
    enemy.pos = (h.pos[0] + 30.0, h.pos[1])
    assert expert_action(g, h) == 15

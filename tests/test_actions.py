from mobai.sim import Game
from mobai.sim.actions import (DIRS, N_ACTIONS, apply_action, dir_to_action,
                               is_valid)
from mobai.rules import RULES


def test_direction_roundtrip():
    for a in range(1, 9):
        dx, dy = DIRS[a - 1]
        assert dir_to_action(dx, dy) == a


def test_dir_to_action_zero():
    assert dir_to_action(0, 0) == 0


def test_movement_changes_position():
    g = Game(seed=1, heroes_per_team=3)
    h = g.ai_hero
    h.pos = (50.0, 50.0)
    start = h.pos
    apply_action(g, h, 1)
    assert h.pos[0] > start[0]
    size = RULES["map_size"]
    assert 0 <= h.pos[0] <= size and 0 <= h.pos[1] <= size


def test_invalid_actions_are_noops():
    g = Game(seed=1, heroes_per_team=3)
    h = g.ai_hero
    assert not is_valid(g, h, 13) or h.skill_cd == 0
    pos = h.pos
    apply_action(g, h, 99)
    assert h.pos == pos
    assert 0 <= N_ACTIONS == 16

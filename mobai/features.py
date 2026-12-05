"""Кодирование состояния игры в вектор наблюдения фиксированной длины."""
import numpy as np

from .rules import RULES
from .sim.actions import (nearest_enemy_hero, nearest_enemy_minion,
                      nearest_enemy_tower, nearest_ally_hero)
from .sim.entities import dist

ROLE_NAMES = ["tank", "mage", "marksman", "assassin", "support"]
MAP = RULES["map_size"]
EPISODE_TICKS = RULES["episode_ticks"]

OBS_DIM = 48
N_ACTIONS = 16


def _slot(target, hero):
    """Кодировка одной цели: [существует, дистанция, отн. x, отн. y, hp%]."""
    if target is None:
        return [0.0, 0.0, 0.0, 0.0, 0.0]
    d = dist(target.pos, hero.pos)
    return [
        1.0,
        min(d / 50.0, 2.0),
        (target.pos[0] - hero.pos[0]) / MAP,
        (target.pos[1] - hero.pos[1]) / MAP,
        target.hp_pct,
    ]


def encode(game, hero):
    enemies_alive = sum(1 for h in game.heroes if h.team != hero.team and h.alive)
    allies_alive = sum(1 for h in game.heroes if h.team == hero.team and h.alive)
    enemy_minions = sum(1 for m in game.minions if m.team != hero.team and m.alive)
    ally_minions = sum(1 for m in game.minions if m.team == hero.team and m.alive)

    eh = nearest_enemy_hero(game, hero)
    em = nearest_enemy_minion(game, hero)
    et = nearest_enemy_tower(game, hero)
    ah = nearest_ally_hero(game, hero)

    base = game.geo.own_base(hero.team)
    enemy_base = game.geo.enemy_base(hero.team)
    near_own_towers = sum(1 for t in game.towers
                          if t.team == hero.team and t.alive
                          and dist(t.pos, hero.pos) < 10.0)
    near_enemy_towers = sum(1 for t in game.towers
                            if t.team != hero.team and t.alive
                            and dist(t.pos, hero.pos) < 10.0)

    obs = []
    obs += [hero.pos[0] / MAP, hero.pos[1] / MAP, hero.hp_pct,
            hero.mana / max(hero.max_mana, 1.0),
            hero.level / RULES["level_max"], min(hero.gold / 3000.0, 2.0),
            1.0 if hero.alive else 0.0]
    obs += _slot(eh, hero)
    obs += _slot(em, hero)
    obs += _slot(et, hero)
    obs += _slot(ah, hero)
    obs += [enemies_alive / 5.0, allies_alive / 5.0,
            enemy_minions / 10.0, ally_minions / 10.0,
            near_enemy_towers / 3.0, near_own_towers / 3.0]
    obs += [game.tick / EPISODE_TICKS,
            1.0 if hero.skill_cd == 0 else 0.0,
            1.0 if dist(hero.pos, base) < 8.0 else 0.0,
            1.0 if dist(hero.pos, enemy_base) < 20.0 else 0.0,
            hero.hp_pct < 0.35,
            1.0 if hero.recall_left > 0 else 0.0]
    obs += [1.0 if hero.role == r else 0.0 for r in ROLE_NAMES]
    obs += [0.0] * (OBS_DIM - len(obs))
    return np.asarray(obs[:OBS_DIM], dtype=np.float32)

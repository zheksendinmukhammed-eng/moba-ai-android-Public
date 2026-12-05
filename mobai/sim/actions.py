"""Пространство действий ИИ-героя (16 дискретных действий)."""
import math

from ..rules import RULES
from .entities import Hero, Minion, Tower, dist
from .items import can_buy, choose_item


def _clamp(hero):
    size = RULES["map_size"]
    hero.pos = (min(max(hero.pos[0], 0.0), size), min(max(hero.pos[1], 0.0), size))

ACTION_NAMES_RU = [
    "Стоять", "Восток", "Северо-восток", "Север", "Северо-запад", "Запад",
    "Юго-запад", "Юг", "Юго-восток", "Атаковать героя", "Добить крипа",
    "Атаковать башню", "Отступить", "Умение", "Купить предмет", "Возврат на базу",
]
N_ACTIONS = len(ACTION_NAMES_RU)
LAST_HIT_SLACK = 1.6

DIRS = [
    (1.0, 0.0), (0.7071, -0.7071), (0.0, -1.0), (-0.7071, -0.7071),
    (-1.0, 0.0), (-0.7071, 0.7071), (0.0, 1.0), (0.7071, 0.7071),
]


def dir_to_action(dx, dy):
    """Квантование направления в одно из 8 действий движения."""
    if abs(dx) < 1e-6 and abs(dy) < 1e-6:
        return 0
    angle = math.atan2(-dy, dx)
    idx = int(round(angle / (math.pi / 4))) % 8
    return idx + 1


def move_action_toward(hero, point):
    return dir_to_action(point[0] - hero.pos[0], point[1] - hero.pos[1])


def action_move_point(game, hero, action):
    dx, dy = DIRS[action - 1]
    return (hero.pos[0] + dx * 10.0, hero.pos[1] + dy * 10.0)


def nearest_enemy_hero(game, hero, max_dist=None):
    return game.nearest(hero, [h for h in game.heroes if h.team != hero.team and h.alive],
                        max_dist)


def nearest_enemy_minion(game, hero, max_dist=None):
    return game.nearest(hero, [m for m in game.minions if m.team != hero.team and m.alive],
                        max_dist)


def lowest_hp_enemy_minion(game, hero, max_dist=None):
    pool = [m for m in game.minions if m.team != hero.team and m.alive
            and (max_dist is None or dist(m.pos, hero.pos) <= max_dist)]
    return min(pool, key=lambda m: m.hp) if pool else None


def nearest_enemy_tower(game, hero, max_dist=None):
    return game.nearest(hero, [t for t in game.towers if t.team != hero.team and t.alive],
                        max_dist)


def nearest_ally_hero(game, hero, max_dist=None):
    return game.nearest(hero, [h for h in game.heroes if h.team == hero.team
                               and h is not hero and h.alive], max_dist)


def is_valid(game, hero, action):
    if not hero.alive:
        return action == 0
    if action == 13:
        return hero.skill_cd == 0 and hero.mana >= hero.skill["mana"] \
            and len(game.enemies_of(hero.team)) > 0
    if action == 14:
        return can_buy(game, hero)
    if action == 15:
        return hero.recall_left == 0
    return 0 <= action < N_ACTIONS


def apply_action(game, hero, action):
    """Применение действия. Неименованные действия безопасно игнорируются."""
    action = int(action)
    if not is_valid(game, hero, action):
        return

    if 1 <= action <= 8:
        point = action_move_point(game, hero, action)
        hero.move_toward(point)
        _clamp(hero)
        hero.recall_left = 0
        return

    if action == 9:
        target = nearest_enemy_hero(game, hero)
        if target is not None:
            if dist(target.pos, hero.pos) <= hero.atk_range:
                game._try_attack(hero, target)
            else:
                hero.move_toward(target.pos)
                _clamp(hero)
                hero.recall_left = 0
        return

    if action == 10:
        target = lowest_hp_enemy_minion(game, hero)
        if target is not None:
            if dist(target.pos, hero.pos) <= hero.atk_range:
                game._try_attack(hero, target)
            else:
                hero.move_toward(target.pos)
                hero.recall_left = 0
        return

    if action == 11:
        target = nearest_enemy_tower(game, hero)
        if target is not None:
            if dist(target.pos, hero.pos) <= hero.atk_range:
                game._try_attack(hero, target)
            else:
                hero.move_toward(target.pos)
                hero.recall_left = 0
        return

    if action == 12:
        base = game.geo.own_base(hero.team)
        hero.move_toward(base)
        _clamp(hero)
        hero.recall_left = 0
        return

    if action == 13:
        game.apply_skill(hero)
        return

    if action == 14:
        item = choose_item(game, hero)
        if item is not None and item["cost"] <= hero.gold:
            hero.apply_item(item)
        return

    if action == 15:
        base = game.geo.own_base(hero.team)
        if dist(hero.pos, base) > 8.0 and hero.recall_left == 0:
            hero.recall_left = game.rules["recall_ticks"]
        return

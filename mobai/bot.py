"""Эксперт-бот: правилный ИИ «хороших решений» для имитационного обучения.

Тактика: играть по своей линии за фронтом своих крипов, last-hit,
отступление при низком HP, помощь союзникам, осторожный пуш башен,
покупки предметов, возврат на базу.
"""
from .sim.actions import move_action_toward, nearest_enemy_hero, nearest_ally_hero
from .sim.entities import dist


def _lane_points(game, hero):
    pts = [tuple(p) for p in game.geo.lanes[hero.lane]]
    if hero.team == "red":
        pts = list(reversed(pts))
    return pts


def _progress(m, pts):
    nxt = pts[min(m.waypoint_idx + 1, len(pts) - 1)]
    return (m.waypoint_idx, -dist(m.pos, nxt))


def lane_front(game, hero):
    pts = _lane_points(game, hero)
    own = [m for m in game.minions if m.team == hero.team and m.lane == hero.lane and m.alive]
    if not own:
        return None
    return max(own, key=lambda m: _progress(m, pts))


def lane_point_behind(game, hero, entity, offset):
    pts = _lane_points(game, hero)
    best = min(pts, key=lambda p: dist(p, entity.pos))
    base = game.geo.own_base(hero.team)
    dx, dy = base[0] - best[0], base[1] - best[1]
    n = max(1e-6, (dx * dx + dy * dy) ** 0.5)
    return (entity.pos[0] + dx / n * offset, entity.pos[1] + dy / n * offset)


def _team_strength_near(game, hero, radius=12.0):
    allies = sum(1 for h in game.heroes if h.team == hero.team and h.alive
                 and h is not hero and dist(h.pos, hero.pos) <= radius)
    enemies = sum(1 for h in game.heroes if h.team != hero.team and h.alive
                  and dist(h.pos, hero.pos) <= radius)
    return allies, enemies


def _last_hit_target(game, hero):
    pool = [m for m in game.minions if m.team != hero.team and m.alive
            and dist(m.pos, hero.pos) <= hero.atk_range]
    if not pool:
        return None
    killable = [m for m in pool if m.hp <= hero.atk * 1.25]
    return min(killable or pool, key=lambda m: m.hp)


def _own_minions_near_tower(game, hero, tower):
    return sum(1 for m in game.minions if m.team == hero.team
               and m.alive and dist(m.pos, tower.pos) < tower.atk_range)


def expert_action(game, hero):
    if not hero.alive:
        return 0

    eh = nearest_enemy_hero(game, hero)
    ah = nearest_ally_hero(game, hero)
    base = game.geo.own_base(hero.team)
    d_eh = dist(eh.pos, hero.pos) if eh else 1e9
    hp = hero.hp_pct
    allies_near, enemies_near = _team_strength_near(game, hero)

    if hp < 0.30:
        return 12

    if hero.recall_left > 0:
        return 0

    if hp < 0.40 and d_eh > 9.0 and dist(hero.pos, base) > 8.0:
        return 15

    from .sim.items import can_buy
    if can_buy(game, hero) and (d_eh > 8.0 or hp > 0.7):
        return 14

    if hero.skill_cd == 0 and hero.mana >= hero.skill["mana"] and eh is not None \
            and d_eh <= hero.skill.get("range", 6.0) * 0.95:
        if eh.hp_pct < 0.45 or (enemies_near >= 2 and allies_near >= 1):
            return 13

    if hp < 0.55 and enemies_near > allies_near + 1:
        return 12

    if eh is not None and d_eh <= hero.atk_range * 1.15 \
            and (allies_near >= enemies_near or eh.hp_pct < 0.35 or hp > 0.7):
        return 9

    if ah is not None and dist(ah.pos, hero.pos) < 12.0 and ah.lane == hero.lane:
        aeh = nearest_enemy_hero(game, ah, max_dist=6.0)
        if aeh is not None and ah.hp_pct < 0.6 and hp > 0.55 \
                and allies_near >= enemies_near:
            if dist(aeh.pos, hero.pos) <= hero.atk_range:
                return 9
            return move_action_toward(hero, aeh.pos)

    last = _last_hit_target(game, hero)
    if last is not None:
        return 10

    et, best_d = None, 1e9
    for t in game.towers:
        if t.team != hero.team and t.alive:
            d = dist(t.pos, hero.pos)
            if d < best_d:
                best_d, et = d, t

    if et is not None and best_d <= hero.atk_range:
        own_near = _own_minions_near_tower(game, hero, et)
        if own_near >= 2 or (enemies_near == 0 and own_near >= 1):
            return 11
        return move_action_toward(hero, lane_point_behind(game, hero, et, et.atk_range + 3.0))

    if et is not None and best_d < et.atk_range + 2.0 \
            and _own_minions_near_tower(game, hero, et) < 2:
        return move_action_toward(hero, lane_point_behind(game, hero, et, et.atk_range + 3.0))

    front = lane_front(game, hero)
    if front is not None and dist(front.pos, hero.pos) > 3.0:
        return move_action_toward(hero, front.pos)

    pts = _lane_points(game, hero)
    target = min(pts, key=lambda p: dist(p, hero.pos))
    if dist(target, hero.pos) < 2.0:
        idx = pts.index(target)
        target = pts[min(idx + 1, len(pts) - 1)]
    return move_action_toward(hero, target)

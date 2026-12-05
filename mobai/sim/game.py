"""Главный цикл симуляции MOBA: волны крипов, бой, башни, экономика, победа."""
import random

from ..rules import RULES
from .entities import Hero, Minion, Tower, dist
from .world import MapGeometry


class Game:
    """Полная партия MOBA. Управляемый герой получает действие через step()."""

    def __init__(self, rules=None, seed=None, heroes_per_team=None,
                 roles_blue=None, roles_red=None, episode_ticks=None,
                 hero_names=None):
        self.rules = dict(rules or RULES)
        self.rng = random.Random(seed)
        self.geo = MapGeometry(self.rules)
        self.tick = 0
        self.done = False
        self.winner = None
        self.episode_ticks = episode_ticks or self.rules["episode_ticks"]
        n = heroes_per_team or self.rules["heroes_per_team"]
        roles_blue = roles_blue or ["tank", "mage", "marksman"][:n]
        roles_red = roles_red or ["assassin", "support", "marksman"][:n]
        roles_blue = (roles_blue + ["marksman"] * n)[:n]
        roles_red = (roles_red + ["marksman"] * n)[:n]
        hero_names = hero_names or {}

        self.heroes = []
        self.minions = []
        self.towers = []
        self.lane_order = ["top", "mid", "bot"]

        for team, roles in (("blue", roles_blue), ("red", roles_red)):
            for i, role in enumerate(roles):
                lane = self.lane_order[i % len(self.lane_order)]
                pos = self.geo.spawn_pos(team, lane)
                name = hero_names.get((team, i), f"{team}_{role}_{i}")
                self.heroes.append(Hero(self.rules, team, role, pos, name, lane))

        for lane in self.lane_order:
            for team, pos, is_base in self.geo.tower_positions(lane):
                self.towers.append(Tower(self.rules, team, lane, pos, is_base=False))
        for team in ("blue", "red"):
            self.towers.append(Tower(self.rules, team, "base",
                                     self.geo.base_tower_pos(team), is_base=True))

        self.wave_count = 0
        self.controllers = {}
        self.ai_hero = self.heroes[0]
        self.stats = {h.name: self._blank_stats() for h in self.heroes}
        self._reward_cfg = self.rules["reward"]
        self._tower_destroyed_prev = 0

    # ------------------------------------------------------------------ утилиты
    @staticmethod
    def _blank_stats():
        return {"dmg_hero": 0.0, "dmg_minion": 0.0, "dmg_tower": 0.0,
                "taken": 0.0, "gold": 0.0, "xp": 0.0, "kills": 0, "deaths": 0}

    def heroes_of(self, team, alive_only=True):
        out = [h for h in self.heroes if h.team == team]
        if alive_only:
            out = [h for h in out if h.alive]
        return out

    def enemies_of(self, team):
        other = "red" if team == "blue" else "blue"
        return [e for e in self.heroes + self.minions + self.towers
                if e.team == other and e.alive]

    def allies_of(self, team):
        return [e for e in self.heroes + self.minions + self.towers
                if e.team == team and e.alive]

    def nearest(self, entity, pool, max_dist=None):
        best, best_d = None, 1e18
        for e in pool:
            d = dist(e.pos, entity.pos)
            if d < best_d and (max_dist is None or d <= max_dist):
                best, best_d = e, d
        return best

    def set_controller(self, team, index, fn):
        """fn(game, hero) -> int действие. По умолчанию — эксперт-бот."""
        self.controllers[(team, index)] = fn

    def set_ai_hero(self, hero):
        self.ai_hero = hero

    # ------------------------------------------------------------------ волны
    def _spawn_wave(self):
        self.wave_count += 1
        siege = self.wave_count % 3 == 0
        for team in ("blue", "red"):
            for lane in self.lane_order:
                for i in range(self.rules["minions_per_wave"]):
                    pos = self.geo.spawn_pos(team, lane)
                    off = 0.6 * i
                    self.minions.append(Minion(self.rules, team, lane,
                                               (pos[0] + off, pos[1] + off),
                                               siege=siege))

    # ------------------------------------------------------------------ бой
    def _deal_damage(self, attacker, target, amount, kind):
        if kind == "physical":
            amount *= attacker.physical_multiplier(target) if isinstance(attacker, Hero) else 1.0
        target.hp -= amount
        name = getattr(attacker, "name", None)
        if name and name in self.stats:
            if isinstance(target, Hero):
                self.stats[name]["dmg_hero"] += amount
            elif isinstance(target, Minion):
                self.stats[name]["dmg_minion"] += amount
            elif isinstance(target, Tower):
                self.stats[name]["dmg_tower"] += amount
        tname = getattr(target, "name", None)
        if tname and tname in self.stats and isinstance(attacker, Hero):
            self.stats[tname]["taken"] += amount
        if isinstance(attacker, Hero) and attacker.lifesteal > 0:
            attacker.hp = min(attacker.max_hp, attacker.hp + amount * attacker.lifesteal)

    def _try_attack(self, attacker, target):
        if target is None or not target.alive:
            return None
        if attacker.cd > 0 or dist(attacker.pos, target.pos) > attacker.atk_range:
            return None
        attacker.cd = attacker.atk_cd_ticks
        self._deal_damage(attacker, target, attacker.atk, "physical")
        return target

    def _minion_step(self, m):
        m.tick_slow()
        m.cd = max(0, m.cd - 1)
        enemies = self.enemies_of(m.team)
        in_range = [e for e in enemies if dist(e.pos, m.pos) <= m.atk_range]
        if in_range:
            target = min(in_range, key=lambda e: (isinstance(e, Hero), e.hp))
            self._try_attack(m, target)
            return
        aggro = [e for e in enemies if dist(e.pos, m.pos) <= m.aggro_range]
        if aggro:
            target = min(aggro, key=lambda e: (isinstance(e, Hero), dist(e.pos, m.pos)))
            m.move_toward(target.pos)
            return
        pts = self.geo.lanes[m.lane]
        if m.team == "red":
            pts = list(reversed(pts))
        if m.waypoint_idx >= len(pts) - 1:
            return
        wp = pts[m.waypoint_idx + 1]
        if dist(m.pos, wp) < 1.0:
            m.waypoint_idx += 1
        m.move_toward(wp)

    def _tower_step(self, t):
        t.cd = max(0, t.cd - 1)
        self._try_attack(t, t.pick_target(self.enemies_of(t.team)))

    # ------------------------------------------------------------------ умения
    def _skill_targets(self, hero):
        kind = hero.skill["type"]
        enemies = [e for e in self.enemies_of(hero.team)
                   if dist(e.pos, hero.pos) <= hero.skill.get("range", 6.0)]
        if kind == "heal":
            allies = [h for h in self.heroes_of(hero.team)
                      if dist(h.pos, hero.pos) <= hero.skill.get("radius", 5.0)
                      and h.hp < h.max_hp * 0.9]
            return enemies, allies
        return enemies, []

    def apply_skill(self, hero):
        s = hero.skill
        if hero.skill_cd > 0 or hero.mana < s["mana"] or not hero.alive:
            return False
        enemies, allies = self._skill_targets(hero)
        if s["type"] == "heal" and not allies and not enemies:
            return False
        if s["type"] != "heal" and not enemies:
            return False
        hero.mana -= s["mana"]
        hero.skill_cd = s["cooldown_ticks"]
        power = hero.skill_power
        if s["type"] == "aoe_damage":
            for e in enemies:
                if dist(e.pos, hero.pos) <= s["radius"]:
                    self._deal_damage(hero, e, power, "magic")
        elif s["type"] == "aoe_slow":
            for e in enemies:
                if dist(e.pos, hero.pos) <= s["radius"]:
                    self._deal_damage(hero, e, power, "magic")
                    e.slow_ticks = 60
        elif s["type"] == "line_shot":
            target = self.nearest(hero, enemies)
            if target is not None:
                dx, dy = target.pos[0] - hero.pos[0], target.pos[1] - hero.pos[1]
                ln = max(1e-6, (dx * dx + dy * dy) ** 0.5)
                ux, uy = dx / ln, dy / ln
                for e in enemies:
                    px, py = e.pos[0] - hero.pos[0], e.pos[1] - hero.pos[1]
                    proj = px * ux + py * uy
                    perp = abs(px * uy - py * ux)
                    if 0 <= proj <= s["range"] and perp <= s.get("width", 1.2):
                        self._deal_damage(hero, e, power, "magic")
        elif s["type"] == "dash_strike":
            target = self.nearest(hero, enemies)
            if target is not None:
                hero.pos = target.pos
                self._deal_damage(hero, target, power, "physical")
        elif s["type"] == "heal":
            for a in allies:
                a.hp = min(a.max_hp, a.hp + power)
        return True

    # ------------------------------------------------------------------ смерть/возрождение
    def _check_deaths(self):
        for m in [m for m in self.minions if m.alive and m.hp <= 0]:
            m.dead = True
        for t in [t for t in self.towers if t.alive and t.hp <= 0]:
            t.dead = True
        for h in [h for h in self.heroes if h.alive and h.hp <= 0]:
            h.dead = True
            h.deaths += 1
            self.stats[h.name]["deaths"] += 1
            h.respawn_left = (self.rules["respawn_base_ticks"]
                              + self.rules["respawn_per_level_ticks"] * h.level)
            h.recall_left = 0
            killer = None
            best_d = 1e18
            for e in self.enemies_of(h.team):
                d = dist(e.pos, h.pos)
                if d < best_d:
                    best_d, killer = d, e
            if isinstance(killer, Hero):
                killer.kills += 1
                killer.gold += 200
                self.stats[killer.name]["gold"] += 200
                self.stats[killer.name]["kills"] += 1
        for m in [m for m in self.minions if m.dead]:
            self.minions.remove(m)

    def _award_minion_death(self, m):
        if m.xp_awarded:
            return
        m.xp_awarded = True
        killer_team = "red" if m.team == "blue" else "blue"
        near = [h for h in self.heroes_of(killer_team) if dist(h.pos, m.pos) <= 12.0]
        if not near:
            near = self.heroes_of(killer_team)
        if near:
            last_hit = min(near, key=lambda h: dist(h.pos, m.pos))
            last_hit.gold += m.gold
            self.stats[last_hit.name]["gold"] += m.gold
            for h in near:
                h.gain_xp(m.xp / len(near))
                self.stats[h.name]["xp"] += m.xp / len(near)

    # ------------------------------------------------------------------ действия героев
    def _hero_housekeeping(self, h):
        h.cd = max(0, h.cd - 1)
        h.skill_cd = max(0, h.skill_cd - 1)
        if not h.alive:
            h.respawn_left -= 1
            if h.respawn_left <= 0:
                h.dead = False
                h.hp = h.max_hp
                h.mana = h.max_mana
                base = self.geo.own_base(h.team)
                h.pos = (base[0], base[1])
            return
        h.tick_slow()
        at_base = dist(h.pos, self.geo.own_base(h.team)) < 6.0
        h.regen_tick(at_base)
        if h.recall_left > 0:
            if self.stats[h.name]["taken"] > h._taken_mark:
                h.recall_left = 0
            else:
                h.recall_left -= 1
                if h.recall_left <= 0:
                    base = self.geo.own_base(h.team)
                    h.pos = (base[0], base[1])
                    h.recall_left = 0

    def _snapshot_taken(self):
        for h in self.heroes:
            h._taken_mark = self.stats[h.name]["taken"]

    # ------------------------------------------------------------------ награды
    def pop_reward(self):
        s = self.stats[self.ai_hero.name]
        cfg = self._reward_cfg
        r = 0.0
        r += s["dmg_hero"] * cfg["hero_damage"]
        r += s["dmg_minion"] * 0.0
        r += s["gold"] * cfg["minion_gold"]
        r += s["xp"] * cfg["xp"]
        r += s["dmg_tower"] * cfg["tower_damage"]
        r += s["kills"] * cfg["kill"]
        r += s["deaths"] * cfg["death"]
        r += s["taken"] * cfg["damage_taken"]
        destroyed = sum(1 for t in self.towers if t.dead and t.team != self.ai_hero.team)
        if self.done and self.winner == self.ai_hero.team:
            r += cfg["win"]
        elif self.done and self.winner is not None and self.winner != self.ai_hero.team:
            r += cfg["lose"]
        prev = getattr(self, "_tower_destroyed_prev", 0)
        r += (destroyed - prev) * cfg["tower_destroy"]
        self._tower_destroyed_prev = destroyed
        for k in s:
            if k in ("kills", "deaths"):
                s[k] = 0
            else:
                s[k] = 0.0
        return r

    # ------------------------------------------------------------------ шаг
    def step(self, action=None):
        from .actions import apply_action
        from ..bot import expert_action

        if self.done:
            return
        self.tick += 1
        if self.tick % self.rules["wave_interval_ticks"] == 1:
            self._spawn_wave()

        self._snapshot_taken()

        for h in self.heroes:
            if h is self.ai_hero:
                if action is not None:
                    apply_action(self, h, action)
            else:
                fn = self.controllers.get((h.team, self.heroes.index(h)))
                if fn is not None:
                    apply_action(self, h, fn(self, h))
                else:
                    apply_action(self, h, expert_action(self, h))

        for m in self.minions:
            if m.alive:
                self._minion_step(m)
        for t in self.towers:
            if t.alive:
                self._tower_step(t)

        for m in [m for m in self.minions if not m.alive]:
            self._award_minion_death(m)
        self._check_deaths()

        for h in self.heroes:
            self._hero_housekeeping(h)

        base_red = next(t for t in self.towers if t.is_base and t.team == "red")
        base_blue = next(t for t in self.towers if t.is_base and t.team == "blue")
        if base_red.hp <= 0:
            self.done, self.winner = True, "blue"
        elif base_blue.hp <= 0:
            self.done, self.winner = True, "red"
        elif self.tick >= self.episode_ticks:
            self.done = True
            hp_r, hp_b = base_red.hp, base_blue.hp
            if abs(hp_r - hp_b) < 1e-6:
                self.winner = None
            else:
                self.winner = "blue" if hp_r < hp_b else "red"

    def reset(self, seed=None):
        self.__init__(rules=self.rules, seed=seed,
                      heroes_per_team=len(self.heroes) // 2,
                      roles_blue=[h.role for h in self.heroes if h.team == "blue"],
                      roles_red=[h.role for h in self.heroes if h.team == "red"],
                      episode_ticks=self.episode_ticks)
        return self

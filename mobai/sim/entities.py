"""Сущности симуляции: крипы, башни, база, герои."""
import math


def dist(a, b):
    return math.hypot(a[0] - b[0], a[1] - b[1])


class Entity:
    """Базовая боевая единица."""

    def __init__(self, team, pos, hp, atk, atk_range, speed, atk_cd_ticks):
        self.team = team
        self.pos = (float(pos[0]), float(pos[1]))
        self.hp = float(hp)
        self.max_hp = float(hp)
        self.atk = float(atk)
        self.atk_range = float(atk_range)
        self.speed = float(speed)
        self.atk_cd_ticks = int(atk_cd_ticks)
        self.cd = 0
        self.slow_ticks = 0
        self.dead = False

    @property
    def alive(self):
        return (not self.dead) and self.hp > 0

    @property
    def hp_pct(self):
        return max(0.0, self.hp / self.max_hp) if self.max_hp > 0 else 0.0

    def move_toward(self, target, dt=1.0):
        d = dist(self.pos, target)
        if d < 1e-6:
            return
        sp = self.speed * (0.5 if self.slowed else 1.0) * dt
        if sp >= d:
            self.pos = (target[0], target[1])
        else:
            self.pos = (
                self.pos[0] + (target[0] - self.pos[0]) / d * sp,
                self.pos[1] + (target[1] - self.pos[1]) / d * sp,
            )

    @property
    def slowed(self):
        return self.slow_ticks > 0

    def tick_slow(self):
        if self.slow_ticks > 0:
            self.slow_ticks -= 1


class Minion(Entity):
    def __init__(self, rules, team, lane, pos, siege=False):
        hp = rules["siege_minion_hp"] if siege else rules["minion_hp"]
        atk = rules["siege_minion_atk"] if siege else rules["minion_atk"]
        super().__init__(team, pos, hp, atk, rules["minion_range"],
                         rules["minion_speed"], atk_cd_ticks=12)
        self.lane = lane
        self.siege = siege
        self.gold = rules["minion_gold"] * (2 if siege else 1)
        self.xp = rules["minion_xp"] * (2 if siege else 1)
        self.waypoint_idx = 0
        self.aggro_range = 6.0
        self.xp_awarded = False


class Tower(Entity):
    def __init__(self, rules, team, lane, pos, is_base=False):
        hp = rules["base_hp"] if is_base else rules["tower_hp"]
        atk = rules["base_atk"] if is_base else rules["tower_atk"]
        rng = rules["base_range"] if is_base else rules["tower_range"]
        super().__init__(team, pos, hp, atk, rng, speed=0.0, atk_cd_ticks=10)
        self.lane = lane
        self.is_base = is_base
        self.gold = rules["tower_gold"] * (3 if is_base else 1)

    def pick_target(self, enemies):
        """Башни приоритизируют крипов, затем героев."""
        minions = [e for e in enemies if isinstance(e, Minion) and e.alive
                   and dist(e.pos, self.pos) <= self.atk_range]
        if minions:
            return min(minions, key=lambda e: e.hp)
        heroes = [e for e in enemies if isinstance(e, Hero) and e.alive
                  and dist(e.pos, self.pos) <= self.atk_range]
        return min(heroes, key=lambda e: e.hp) if heroes else None


class Hero(Entity):
    def __init__(self, rules, team, role, pos, name, lane="mid"):
        st = rules["roles"][role]
        super().__init__(team, pos, st["hp"], st["atk"], st["range"],
                         st["speed"], atk_cd_ticks=10)
        self.role = role
        self.name = name
        self.lane = lane
        self.max_mana = float(st["mana"])
        self.mana = float(st["mana"])
        self.hp_regen = float(st["hp_regen"]) / rules["tick_rate_hz"]
        self.mana_regen = 2.0 / rules["tick_rate_hz"]
        self.level = 1
        self.xp = 0.0
        self.gold = 300.0
        self.items = []
        self.skill = rules["skills"][role]
        self.skill_cd = 0
        self.respawn_left = 0
        self.recall_left = 0
        self.kills = 0
        self.deaths = 0
        self.armor = 0.0
        self.magic_resist = 0.0
        self.lifesteal = 0.0
        self.ability_power = 0.0
        self.pen = 0.0
        self.dash_until = -1
        self.dash_dir = (0.0, 0.0)

    # --- прогресс ---
    def gain_xp(self, amount):
        cap = self._rules_level_max()
        self.xp += amount
        while self.level < cap and self.xp >= self.level * 100.0:
            self.xp -= self.level * 100.0
            self._level_up()

    def _rules_level_max(self):
        from ..rules import RULES
        return RULES["level_max"]

    def _level_up(self):
        from ..rules import RULES
        self.level += 1
        self.max_hp *= 1.0 + RULES["levelup_hp_pct"]
        self.hp = min(self.max_hp, self.hp + self.max_hp * 0.25)
        self.atk *= 1.0 + RULES["levelup_atk_pct"]

    # --- предметы ---
    def apply_item(self, item):
        self.items.append(item["name"])
        self.gold -= item["cost"]
        self.atk += item.get("atk", 0)
        self.max_hp += item.get("hp", 0)
        self.hp += item.get("hp", 0)
        self.armor += item.get("armor", 0)
        self.magic_resist += item.get("magic_resist", 0)
        self.speed += item.get("speed", 0)
        self.lifesteal += item.get("lifesteal", 0)
        self.ability_power += item.get("ap", 0)
        self.pen += item.get("pen", 0)

    # --- урон ---
    @property
    def skill_power(self):
        return self.skill.get("power", 0) + self.ability_power

    def physical_multiplier(self, target):
        armor = max(0.0, getattr(target, "armor", 0.0) - self.pen)
        return 100.0 / (100.0 + armor)

    def regen_tick(self, at_base):
        if not self.alive:
            return
        mult = 3.0 if at_base else 1.0
        self.hp = min(self.max_hp, self.hp + self.hp_regen * mult)
        self.mana = min(self.max_mana, self.mana + self.mana_regen)

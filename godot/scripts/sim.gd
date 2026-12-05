class_name Sim
## Порт Python-симуляции (mobai/sim) на GDScript.
## Единые правила: config/game_rules.json — тот же файл, что и для Python.

var R: Dictionary = {}
var tick: int = 0
var done: bool = false
var winner: String = ""          # "blue" | "red" | "draw"
var episode_ticks: int = 900
var heroes: Array = []
var minions: Array = []
var towers: Array = []
var wave_count: int = 0
var ai_hero: Dictionary = {}
var lanes: Dictionary = {}
var bases: Dictionary = {}
var _stats: Dictionary = {}      # name -> {dmg_hero, dmg_minion, dmg_tower, taken, gold, xp, kills, deaths}
var _reward: Dictionary = {}
var _tower_down_prev: int = 0
var _reward_accum: float = 0.0


func _blank_stats() -> Dictionary:
	return {"dmg_hero": 0.0, "dmg_minion": 0.0, "dmg_tower": 0.0,
			"taken": 0.0, "gold": 0.0, "xp": 0.0, "kills": 0, "deaths": 0}


func setup(rules: Dictionary, heroes_per_team: int = 3, episode_ticks_override: int = -1) -> void:
	R = rules
	tick = 0
	done = false
	winner = ""
	wave_count = 0
	episode_ticks = episode_ticks_override if episode_ticks_override > 0 else int(R["episode_ticks"])
	_reward = R["reward"]
	_tower_down_prev = 0
	_reward_accum = 0.0
	heroes = []
	minions = []
	towers = []
	_stats = {}
	lanes = {}
	for lane_name in R["lanes"]:
		var pts: Array = []
		for p in R["lanes"][lane_name]:
			pts.append(Vector2(float(p[0]), float(p[1])))
		lanes[lane_name] = pts
	bases = {"blue": Vector2(R["bases"]["blue"][0], R["bases"]["blue"][1]),
			 "red": Vector2(R["bases"]["red"][0], R["bases"]["red"][1])}
	var role_names: Array = ["tank", "mage", "marksman", "assassin", "support"]
	var lane_order: Array = ["top", "mid", "bot"]
	for team in ["blue", "red"]:
		for i in range(heroes_per_team):
			var role: String = role_names[i % role_names.size()]
			var hero := make_hero(team, role, lane_order[i % lane_order.size()], i)
			heroes.append(hero)
	for lane_name in ["top", "mid", "bot"]:
		for entry in tower_positions(lane_name):
			towers.append(make_tower(entry["team"], lane_name, entry["pos"], false))
	for team in ["blue", "red"]:
		towers.append(make_tower(team, "base", base_tower_pos(team), true))
	ai_hero = heroes[0]


# ------------------------------------------------------------------ фабрики
func make_hero(team: String, role: String, lane: String, idx: int) -> Dictionary:
	var st: Dictionary = R["roles"][role]
	var sk: Dictionary = R["skills"][role]
	var name := "%s_%s_%d" % [team, role, idx]
	var hero := {
		"kind": "hero", "team": team, "role": role, "lane": lane, "name": name,
		"pos": bases[team], "hp": float(st["hp"]), "max_hp": float(st["hp"]),
		"atk": float(st["atk"]), "atk_range": float(st["range"]),
		"speed": float(st["speed"]), "cd": 0, "atk_cd": 10,
		"max_mana": float(st["mana"]), "mana": float(st["mana"]),
		"hp_regen": float(st["hp_regen"]) / float(R["tick_rate_hz"]),
		"level": 1, "xp": 0.0, "gold": 300.0, "items": [],
		"skill": sk, "skill_cd": 0, "respawn_left": 0, "recall_left": 0,
		"kills": 0, "deaths": 0,
		"armor": 0.0, "magic_resist": 0.0, "lifesteal": 0.0,
		"ability_power": 0.0, "pen": 0.0, "slow_ticks": 0, "dead": false,
		"taken_mark": 0.0,
	}
	_stats[name] = _blank_stats()
	return hero


func make_tower(team: String, lane: String, pos: Vector2, is_base: bool) -> Dictionary:
	return {
		"kind": "tower", "team": team, "lane": lane, "is_base": is_base,
		"pos": pos, "hp": float(R["base_hp"] if is_base else R["tower_hp"]),
		"max_hp": float(R["base_hp"] if is_base else R["tower_hp"]),
		"atk": float(R["base_atk"] if is_base else R["tower_atk"]),
		"atk_range": float(R["base_range"] if is_base else R["tower_range"]),
		"speed": 0.0, "cd": 0, "atk_cd": 10, "dead": false, "slow_ticks": 0,
		"gold": float(R["tower_gold"]) * (3.0 if is_base else 1.0),
	}


func make_minion(team: String, lane: String, siege: bool, offset: float) -> Dictionary:
	var hp: float = float(R["siege_minion_hp"] if siege else R["minion_hp"])
	var atk: float = float(R["siege_minion_atk"] if siege else R["minion_atk"])
	return {
		"kind": "minion", "team": team, "lane": lane, "siege": siege,
		"pos": bases[team] + Vector2(offset, offset), "hp": hp, "max_hp": hp,
		"atk": atk, "atk_range": float(R["minion_range"]),
		"speed": float(R["minion_speed"]), "cd": 0, "atk_cd": 12,
		"waypoint_idx": 0, "aggro_range": 6.0, "xp_awarded": false,
		"dead": false, "slow_ticks": 0,
		"gold": float(R["minion_gold"]) * (2.0 if siege else 1.0),
		"xp": float(R["minion_xp"]) * (2.0 if siege else 1.0),
	}


# ------------------------------------------------------------------ геометрия
func polyline_length(points: Array) -> float:
	var total := 0.0
	for i in range(points.size() - 1):
		total += points[i].distance_to(points[i + 1])
	return total


func point_at_fraction(points: Array, f: float) -> Vector2:
	f = clampf(f, 0.0, 1.0)
	var want := polyline_length(points) * f
	var acc := 0.0
	for i in range(points.size() - 1):
		var seg := points[i].distance_to(points[i + 1])
		if acc + seg >= want or i == points.size() - 2:
			var t := 0.0 if seg < 0.000001 else (want - acc) / seg
			t = clampf(t, 0.0, 1.0)
			return points[i].lerp(points[i + 1], t)
		acc += seg
	return points[points.size() - 1]


func tower_positions(lane_name: String) -> Array:
	var out: Array = []
	var pts: Array = lanes[lane_name]
	var red_pts: Array = []
	for i in range(pts.size() - 1, -1, -1):
		red_pts.append(pts[i])
	var n: int = int(R["towers_per_lane"])
	for i in range(n):
		var f := 0.18 + 0.22 * i
		out.append({"team": "blue", "pos": point_at_fraction(pts, f)})
		out.append({"team": "red", "pos": point_at_fraction(red_pts, f)})
	return out


func base_tower_pos(team: String) -> Vector2:
	var b: Vector2 = bases[team]
	var ox := -4.0 if team == "blue" else 4.0
	return Vector2(b.x + ox, b.y - ox)


func own_base(team: String) -> Vector2:
	return bases[team]


func enemy_base(team: String) -> Vector2:
	return bases["red"] if team == "blue" else bases["blue"]


func lane_points_for(hero: Dictionary) -> Array:
	var pts: Array = lanes[hero["lane"]]
	if hero["team"] == "red":
		pts.invert()
	return pts


# ------------------------------------------------------------------ запросы
func alive_heroes(team: String) -> Array:
	var out: Array = []
	for h in heroes:
		if h["team"] == team and is_alive(h):
			out.append(h)
	return out


func enemies_of(team: String) -> Array:
	var other := "red" if team == "blue" else "blue"
	var out: Array = []
	for e in heroes + minions + towers:
		if e["team"] == other and is_alive(e):
			out.append(e)
	return out


func is_alive(e: Dictionary) -> bool:
	return (not e["dead"]) and e["hp"] > 0.0


func nearest(from: Dictionary, pool: Array) -> Dictionary:
	var best: Dictionary = {}
	var best_d := 1e18
	for e in pool:
		var d: float = e["pos"].distance_to(from["pos"])
		if d < best_d:
			best_d = d
			best = e
	return best


func nearest_of_kind(from: Dictionary, kind: String, enemy_team: bool) -> Dictionary:
	var other := "red" if from["team"] == "blue" else "blue"
	var pool: Array = []
	for e in heroes:
		if kind == "hero" and e["team"] == (other if enemy_team else from["team"]) \
				and is_alive(e) and e != from:
			pool.append(e)
	for e in minions:
		if kind == "minion" and e["team"] == (other if enemy_team else from["team"]) and is_alive(e):
			pool.append(e)
	for e in towers:
		if kind == "tower" and e["team"] == (other if enemy_team else from["team"]) and is_alive(e):
			pool.append(e)
	return nearest(from, pool)


# ------------------------------------------------------------------ бой
func deal_damage(attacker: Dictionary, target: Dictionary, amount: float, kind: String) -> void:
	if kind == "physical" and attacker["kind"] == "hero":
		var armor: float = maxf(0.0, float(target.get("armor", 0.0)) - float(attacker["pen"]))
		amount *= 100.0 / (100.0 + armor)
	target["hp"] -= amount
	var aname: String = attacker.get("name", "")
	if _stats.has(aname):
		if target["kind"] == "hero":
			_stats[aname]["dmg_hero"] += amount
		elif target["kind"] == "minion":
			_stats[aname]["dmg_minion"] += amount
		elif target["kind"] == "tower":
			_stats[aname]["dmg_tower"] += amount
	var tname: String = target.get("name", "")
	if _stats.has(tname) and attacker["kind"] == "hero":
		_stats[tname]["taken"] += amount
	if attacker["kind"] == "hero" and float(attacker["lifesteal"]) > 0.0:
		attacker["hp"] = minf(float(attacker["max_hp"]), float(attacker["hp"]) + amount * float(attacker["lifesteal"]))


func try_attack(attacker: Dictionary, target: Dictionary) -> void:
	if target.is_empty() or not is_alive(target):
		return
	if int(attacker["cd"]) > 0 or attacker["pos"].distance_to(target["pos"]) > float(attacker["atk_range"]):
		return
	attacker["cd"] = int(attacker["atk_cd"])
	deal_damage(attacker, target, float(attacker["atk"]), "physical")


func move_toward(e: Dictionary, target: Vector2) -> void:
	var d := e["pos"].distance_to(target)
	if d < 0.000001:
		return
	var sp: float = float(e["speed"]) * (0.5 if int(e.get("slow_ticks", 0)) > 0 else 1.0)
	if sp >= d:
		e["pos"] = target
	else:
		e["pos"] = e["pos"] + (target - e["pos"]) / d * sp
	var size: float = float(R["map_size"])
	e["pos"] = Vector2(clampf(e["pos"].x, 0.0, size), clampf(e["pos"].y, 0.0, size))


# ------------------------------------------------------------------ волны
func spawn_wave() -> void:
	wave_count += 1
	var siege := wave_count % 3 == 0
	for team in ["blue", "red"]:
		for lane_name in ["top", "mid", "bot"]:
			for i in range(int(R["minions_per_wave"])):
				minions.append(make_minion(team, lane_name, siege, 0.6 * i))


# ------------------------------------------------------------------ шаги сущностей
func minion_step(m: Dictionary) -> void:
	if int(m["slow_ticks"]) > 0:
		m["slow_ticks"] -= 1
	m["cd"] = maxi(0, int(m["cd"]) - 1)
	var enemies := enemies_of(m["team"])
	var in_range: Array = []
	var aggro: Array = []
	for e in enemies:
		var d: float = e["pos"].distance_to(m["pos"])
		if d <= float(m["atk_range"]):
			in_range.append(e)
		elif d <= float(m["aggro_range"]):
			aggro.append(e)
	if not in_range.is_empty():
		in_range.sort_custom(func(a, b):
			var pa := 1 if a["kind"] == "hero" else 0
			var pb := 1 if b["kind"] == "hero" else 0
			if pa != pb:
				return pa < pb
			return float(a["hp"]) < float(b["hp"]))
		try_attack(m, in_range[0])
		return
	if not aggro.is_empty():
		aggro.sort_custom(func(a, b):
			var pa := 1 if a["kind"] == "hero" else 0
			var pb := 1 if b["kind"] == "hero" else 0
			if pa != pb:
				return pa < pb
			return a["pos"].distance_to(m["pos"]) < b["pos"].distance_to(m["pos"]))
		move_toward(m, aggro[0]["pos"])
		return
	var pts: Array = lanes[m["lane"]]
	if m["team"] == "red":
		var rev: Array = []
		for i in range(pts.size() - 1, -1, -1):
			rev.append(pts[i])
		pts = rev
	if int(m["waypoint_idx"]) >= pts.size() - 1:
		return
	var wp: Vector2 = pts[int(m["waypoint_idx"]) + 1]
	if m["pos"].distance_to(wp) < 1.0:
		m["waypoint_idx"] = int(m["waypoint_idx"]) + 1
	move_toward(m, wp)


func tower_step(t: Dictionary) -> void:
	t["cd"] = maxi(0, int(t["cd"]) - 1)
	var enemies := enemies_of(t["team"])
	var best_minion: Dictionary = {}
	var best_hero: Dictionary = {}
	for e in enemies:
		if e["pos"].distance_to(t["pos"]) > float(t["atk_range"]):
			continue
		if e["kind"] == "minion":
			if best_minion.is_empty() or float(e["hp"]) < float(best_minion["hp"]):
				best_minion = e
		elif e["kind"] == "hero":
			if best_hero.is_empty() or float(e["hp"]) < float(best_hero["hp"]):
				best_hero = e
	if not best_minion.is_empty():
		try_attack(t, best_minion)
	elif not best_hero.is_empty():
		try_attack(t, best_hero)


func apply_skill(hero: Dictionary) -> bool:
	var s: Dictionary = hero["skill"]
	if int(hero["skill_cd"]) > 0 or float(hero["mana"]) < float(s["mana"]) or not is_alive(hero):
		return false
	var enemies := enemies_of(hero["team"])
	var in_range: Array = []
	for e in enemies:
		if e["pos"].distance_to(hero["pos"]) <= float(s.get("range", 6.0)):
			in_range.append(e)
	if s["type"] != "heal" and in_range.is_empty():
		return false
	hero["mana"] -= float(s["mana"])
	hero["skill_cd"] = int(s["cooldown_ticks"])
	var power: float = float(s["power"]) + float(hero["ability_power"])
	match String(s["type"]):
		"aoe_damage":
			for e in in_range:
				if e["pos"].distance_to(hero["pos"]) <= float(s["radius"]):
					deal_damage(hero, e, power, "magic")
		"aoe_slow":
			for e in in_range:
				if e["pos"].distance_to(hero["pos"]) <= float(s["radius"]):
					deal_damage(hero, e, power, "magic")
					e["slow_ticks"] = 60
		"line_shot":
			if not in_range.is_empty():
				var target: Dictionary = nearest(hero, in_range)
				var dir: Vector2 = (target["pos"] - hero["pos"]).normalized()
				for e in in_range:
					var rel: Vector2 = e["pos"] - hero["pos"]
					var proj := rel.dot(dir)
					var perp: float = absf(rel.x * dir.y - rel.y * dir.x)
					if proj >= 0.0 and proj <= float(s["range"]) and perp <= float(s.get("width", 1.2)):
						deal_damage(hero, e, power, "magic")
		"dash_strike":
			if not in_range.is_empty():
				var target2: Dictionary = nearest(hero, in_range)
				hero["pos"] = target2["pos"]
				deal_damage(hero, target2, power, "physical")
		"heal":
			for a in alive_heroes(hero["team"]):
				if a["pos"].distance_to(hero["pos"]) <= float(s.get("radius", 5.0)) \
						and float(a["hp"]) < float(a["max_hp"]) * 0.9:
					a["hp"] = minf(float(a["max_hp"]), float(a["hp"]) + power)
	return true


# ------------------------------------------------------------------ магазин
func choose_item(hero: Dictionary) -> Dictionary:
	var owned: Array = hero["items"]
	var build: Array = R["builds"][hero["role"]]
	var counts := {"tank": 0, "mage": 0, "marksman": 0, "assassin": 0, "support": 0}
	var avg_armor := 0.0
	var enemy_n := 0
	for e in heroes:
		if e["team"] != hero["team"]:
			counts[e["role"]] += 1
			avg_armor += float(e["armor"])
			enemy_n += 1
	avg_armor = avg_armor / maxf(1.0, float(enemy_n))

	if (hero["role"] == "marksman" or hero["role"] == "assassin") \
			and avg_armor >= 40.0 and not owned.has("Пронзающий клинок"):
		return find_item("Пронзающий клинок")
	if int(counts["assassin"]) >= 2 and float(hero["armor"]) < 30.0 \
			and not owned.has("Титановый доспех"):
		return find_item("Титановый доспех")
	if int(counts["mage"]) >= 2 and float(hero["magic_resist"]) < 35.0 \
			and not owned.has("Мистический плащ"):
		return find_item("Мистический плащ")
	if int(hero["deaths"]) >= 3 and float(hero["armor"]) + float(hero["magic_resist"]) < 40.0 \
			and not owned.has("Аegis стража"):
		return find_item("Аegis стража")
	for item_name in build:
		if not owned.has(item_name):
			return find_item(item_name)
	return {}


func find_item(item_name: String) -> Dictionary:
	for item in R["shop"]:
		if item["name"] == item_name:
			return item
	return {}


func can_buy(hero: Dictionary) -> bool:
	var item := choose_item(hero)
	return not item.is_empty() and float(item["cost"]) <= float(hero["gold"])


# ------------------------------------------------------------------ смерти/награды
func award_minion_death(m: Dictionary) -> void:
	if bool(m["xp_awarded"]):
		return
	m["xp_awarded"] = true
	var killer_team := "red" if m["team"] == "blue" else "blue"
	var near: Array = []
	for h in alive_heroes(killer_team):
		if h["pos"].distance_to(m["pos"]) <= 12.0:
			near.append(h)
	if near.is_empty():
		near = alive_heroes(killer_team)
	if near.is_empty():
		return
	var last_hit: Dictionary = near[0]
	for h in near:
		if h["pos"].distance_to(m["pos"]) < last_hit["pos"].distance_to(m["pos"]):
			last_hit = h
	last_hit["gold"] += float(m["gold"])
	_stats[last_hit["name"]]["gold"] += float(m["gold"])
	for h in near:
		gain_xp(h, float(m["xp"]) / near.size())
		_stats[h["name"]]["xp"] += float(m["xp"]) / near.size()


func gain_xp(hero: Dictionary, amount: float) -> void:
	hero["xp"] = float(hero["xp"]) + amount
	while int(hero["level"]) < int(R["level_max"]) and float(hero["xp"]) >= float(hero["level"]) * 100.0:
		hero["xp"] = float(hero["xp"]) - float(hero["level"]) * 100.0
		hero["level"] = int(hero["level"]) + 1
		hero["max_hp"] *= 1.0 + float(R["levelup_hp_pct"])
		hero["hp"] = minf(float(hero["max_hp"]), float(hero["hp"]) + float(hero["max_hp"]) * 0.25)
		hero["atk"] *= 1.0 + float(R["levelup_atk_pct"])


func check_deaths() -> void:
	for m in minions.duplicate():
		if m["hp"] <= 0.0:
			m["dead"] = true
	for t in towers.duplicate():
		if t["hp"] <= 0.0:
			t["dead"] = true
	for h in heroes:
		if h["hp"] <= 0.0 and is_alive(h):
			h["dead"] = true
			h["deaths"] = int(h["deaths"]) + 1
			_stats[h["name"]]["deaths"] += 1
			h["respawn_left"] = int(R["respawn_base_ticks"]) + int(R["respawn_per_level_ticks"]) * int(h["level"])
			h["recall_left"] = 0
			var killer: Dictionary = {}
			var best_d := 1e18
			for e in enemies_of(h["team"]):
				var d: float = e["pos"].distance_to(h["pos"])
				if d < best_d:
					best_d = d
					killer = e
			if not killer.is_empty() and killer["kind"] == "hero":
				killer["kills"] = int(killer["kills"]) + 1
				killer["gold"] += 200.0
				_stats[killer["name"]]["gold"] += 200.0
				_stats[killer["name"]]["kills"] += 1
	for m in minions.duplicate():
		if m["hp"] <= 0.0:
			award_minion_death(m)
			minions.erase(m)


func snapshot_taken() -> void:
	for h in heroes:
		h["taken_mark"] = float(_stats[h["name"]]["taken"])


func hero_housekeeping(h: Dictionary) -> void:
	h["cd"] = maxi(0, int(h["cd"]) - 1)
	h["skill_cd"] = maxi(0, int(h["skill_cd"]) - 1)
	if int(h["slow_ticks"]) > 0:
		h["slow_ticks"] -= 1
	if not is_alive(h):
		h["respawn_left"] = int(h["respawn_left"]) - 1
		if int(h["respawn_left"]) <= 0:
			h["dead"] = false
			h["hp"] = float(h["max_hp"])
			h["mana"] = float(h["max_mana"])
			h["pos"] = bases[h["team"]]
		return
	var at_base := h["pos"].distance_to(bases[h["team"]]) < 6.0
	var mult := 3.0 if at_base else 1.0
	h["hp"] = minf(float(h["max_hp"]), float(h["hp"]) + float(h["hp_regen"]) * mult)
	h["mana"] = minf(float(h["max_mana"]), float(h["mana"]) + 0.2)
	if int(h["recall_left"]) > 0:
		if float(_stats[h["name"]]["taken"]) > float(h["taken_mark"]):
			h["recall_left"] = 0
		else:
			h["recall_left"] = int(h["recall_left"]) - 1
			if int(h["recall_left"]) <= 0:
				h["pos"] = bases[h["team"]]
				h["recall_left"] = 0


# ------------------------------------------------------------------ действия
func dir_to_action(d: Vector2) -> int:
	if absf(d.x) < 0.000001 and absf(d.y) < 0.000001:
		return 0
	var angle := atan2(-d.y, d.x)
	var idx := int(round(angle / (PI / 4.0))) % 8
	return idx + 1


func move_action_toward(hero: Dictionary, point: Vector2) -> int:
	return dir_to_action(point - hero["pos"])


func is_valid(hero: Dictionary, action: int) -> bool:
	if not is_alive(hero):
		return action == 0
	match action:
		13:
			return int(hero["skill_cd"]) == 0 and float(hero["mana"]) >= float(hero["skill"]["mana"]) \
					and not enemies_of(hero["team"]).is_empty()
		14:
			return can_buy(hero)
		15:
			return int(hero["recall_left"]) == 0
		_:
			return action >= 0 and action < 16


func apply_action(hero: Dictionary, action: int) -> void:
	if not is_valid(hero, action):
		return
	if action >= 1 and action <= 8:
		var dirs := [Vector2.RIGHT, Vector2(0.7071, -0.7071), Vector2.UP,
					 Vector2(-0.7071, -0.7071), Vector2.LEFT, Vector2(-0.7071, 0.7071),
					 Vector2.DOWN, Vector2(0.7071, 0.7071)]
		move_toward(hero, hero["pos"] + dirs[action - 1] * 10.0)
		hero["recall_left"] = 0
		return
	if action == 9 or action == 10 or action == 11:
		var kind := "hero" if action == 9 else ("minion" if action == 10 else "tower")
		var target := nearest_of_kind(hero, kind, true)
		if action == 10 and not target.is_empty():
			var pool: Array = []
			for m in minions:
				if m["team"] != hero["team"] and is_alive(m) \
						and m["pos"].distance_to(hero["pos"]) <= float(hero["atk_range"]):
					pool.append(m)
			if not pool.is_empty():
				var lowest: Dictionary = pool[0]
				for m2 in pool:
					if float(m2["hp"]) < float(lowest["hp"]):
						lowest = m2
				target = lowest
		if not target.is_empty():
			if target["pos"].distance_to(hero["pos"]) <= float(hero["atk_range"]):
				try_attack(hero, target)
			else:
				move_toward(hero, target["pos"])
				hero["recall_left"] = 0
		return
	if action == 12:
		move_toward(hero, bases[hero["team"]])
		hero["recall_left"] = 0
		return
	if action == 13:
		apply_skill(hero)
		return
	if action == 14:
		var item := choose_item(hero)
		if not item.is_empty() and float(item["cost"]) <= float(hero["gold"]):
			buy_item(hero, item)
		return
	if action == 15:
		if hero["pos"].distance_to(bases[hero["team"]]) > 8.0 and int(hero["recall_left"]) == 0:
			hero["recall_left"] = int(R["recall_ticks"])
		return


func buy_item(hero: Dictionary, item: Dictionary) -> void:
	hero["items"].append(item["name"])
	hero["gold"] -= float(item["cost"])
	hero["atk"] += float(item.get("atk", 0.0))
	hero["max_hp"] += float(item.get("hp", 0.0))
	hero["hp"] += float(item.get("hp", 0.0))
	hero["armor"] += float(item.get("armor", 0.0))
	hero["magic_resist"] += float(item.get("magic_resist", 0.0))
	hero["speed"] += float(item.get("speed", 0.0))
	hero["lifesteal"] += float(item.get("lifesteal", 0.0))
	hero["ability_power"] += float(item.get("ap", 0.0))
	hero["pen"] += float(item.get("pen", 0.0))


# ------------------------------------------------------------------ награды
func pop_reward() -> float:
	var s: Dictionary = _stats[ai_hero["name"]]
	var cfg: Dictionary = R["reward"]
	var r := 0.0
	r += float(s["dmg_hero"]) * float(cfg["hero_damage"])
	r += float(s["gold"]) * float(cfg["minion_gold"])
	r += float(s["xp"]) * float(cfg["xp"])
	r += float(s["dmg_tower"]) * float(cfg["tower_damage"])
	r += int(s["kills"]) * float(cfg["kill"])
	r += int(s["deaths"]) * float(cfg["death"])
	r += float(s["taken"]) * float(cfg["damage_taken"])
	var destroyed := 0
	for t in towers:
		if t["dead"] and t["team"] != ai_hero["team"]:
			destroyed += 1
	r += (destroyed - _tower_down_prev) * float(cfg["tower_destroy"])
	_tower_down_prev = destroyed
	if done and winner == ai_hero["team"]:
		r += float(cfg["win"])
	elif done and winner != "" and winner != ai_hero["team"]:
		r += float(cfg["lose"])
	for k in s:
		if k == "kills" or k == "deaths":
			s[k] = 0
		else:
			s[k] = 0.0
	return r


# ------------------------------------------------------------------ главный шаг
func step(action: int) -> void:
	if done:
		return
	tick += 1
	if tick % int(R["wave_interval_ticks"]) == 1:
		spawn_wave()
	snapshot_taken()
	for h in heroes:
		if h == ai_hero:
			apply_action(h, action)
		else:
			apply_action(h, Expert.decide(self, h))
	for m in minions.duplicate():
		if is_alive(m):
			minion_step(m)
	for t in towers:
		if is_alive(t):
			tower_step(t)
	check_deaths()
	for h in heroes:
		hero_housekeeping(h)
	var base_red: Dictionary = {}
	var base_blue: Dictionary = {}
	for t in towers:
		if t["is_base"]:
			if t["team"] == "red":
				base_red = t
			else:
				base_blue = t
	if float(base_red["hp"]) <= 0.0:
		done = true
		winner = "blue"
	elif float(base_blue["hp"]) <= 0.0:
		done = true
		winner = "red"
	elif tick >= episode_ticks:
		done = true
		if absf(float(base_red["hp"]) - float(base_blue["hp"])) < 0.000001:
			winner = "draw"
		else:
			winner = "blue" if float(base_red["hp"]) < float(base_blue["hp"]) else "red"

class_name Expert
## Порт эксперт-бота (mobai/bot.py) на GDScript: тактика «хороших решений».


static func lane_points(game: Sim, hero: Dictionary) -> Array:
	var pts: Array = game.lanes[hero["lane"]]
	if hero["team"] == "red":
		var rev: Array = []
		for i in range(pts.size() - 1, -1, -1):
			rev.append(pts[i])
		pts = rev
	return pts


static func lane_front(game: Sim, hero: Dictionary) -> Dictionary:
	var pts := lane_points(game, hero)
	var best: Dictionary = {}
	var best_key := Vector2i(-1, -2147483648)
	for m in game.minions:
		if m["team"] == hero["team"] and m["lane"] == hero["lane"] and game.is_alive(m):
			var wi: int = int(m["waypoint_idx"]) + 1
			var nxt: Vector2 = pts[mini(wi, pts.size() - 1)]
			var key := Vector2i(wi, int(-m["pos"].distance_to(nxt) * 1000.0))
			if best.is_empty() or key.x > best_key.x \
					or (key.x == best_key.x and key.y > best_key.y):
				best = m
				best_key = key
	return best


static func lane_point_behind(game: Sim, entity: Dictionary, offset: float) -> Vector2:
	var pts := lane_points(game, entity)
	var closest: Vector2 = pts[0]
	for p in pts:
		if p.distance_to(entity["pos"]) < closest.distance_to(entity["pos"]):
			closest = p
	var base: Vector2 = game.bases[entity["team"]]
	var dir: Vector2 = (base - closest).normalized()
	return entity["pos"] + dir * offset


static func team_strength_near(game: Sim, hero: Dictionary) -> Vector2i:
	var allies := 0
	var enemies := 0
	for h in game.heroes:
		if not game.is_alive(h):
			continue
		var d: float = h["pos"].distance_to(hero["pos"])
		if d > 12.0:
			continue
		if h == hero:
			continue
		if h["team"] == hero["team"]:
			allies += 1
		else:
			enemies += 1
	return Vector2i(allies, enemies)


static func last_hit_target(game: Sim, hero: Dictionary) -> Dictionary:
	var best: Dictionary = {}
	for m in game.minions:
		if m["team"] == hero["team"] or not game.is_alive(m):
			continue
		if m["pos"].distance_to(hero["pos"]) > float(hero["atk_range"]):
			continue
		if best.is_empty() or float(m["hp"]) < float(best["hp"]):
			best = m
	return best


static func own_minions_near_tower(game: Sim, hero: Dictionary, tower: Dictionary) -> int:
	var n := 0
	for m in game.minions:
		if m["team"] == hero["team"] and game.is_alive(m) \
				and m["pos"].distance_to(tower["pos"]) < float(tower["atk_range"]):
			n += 1
	return n


static func decide(game: Sim, hero: Dictionary) -> int:
	if not game.is_alive(hero):
		return 0
	var eh: Dictionary = game.nearest_of_kind(hero, "hero", true)
	var ah: Dictionary = game.nearest_of_kind(hero, "hero", false)
	var base: Vector2 = game.bases[hero["team"]]
	var d_eh: float = eh["pos"].distance_to(hero["pos"]) if not eh.is_empty() else 1e9
	var hp: float = float(hero["hp"]) / float(hero["max_hp"])
	var strength := team_strength_near(game, hero)
	var allies_near: int = strength.x
	var enemies_near: int = strength.y

	if hp < 0.30:
		return 12
	if int(hero["recall_left"]) > 0:
		return 0
	if hp < 0.40 and d_eh > 9.0 and hero["pos"].distance_to(base) > 8.0:
		return 15
	if game.can_buy(hero) and (d_eh > 8.0 or hp > 0.7):
		return 14
	if int(hero["skill_cd"]) == 0 and float(hero["mana"]) >= float(hero["skill"]["mana"]) \
			and not eh.is_empty() \
			and d_eh <= float(hero["skill"].get("range", 6.0)) * 0.95:
		var eh_hp: float = float(eh["hp"]) / float(eh["max_hp"])
		if eh_hp < 0.45 or (enemies_near >= 2 and allies_near >= 1):
			return 13
	if hp < 0.55 and enemies_near > allies_near + 1:
		return 12
	if not eh.is_empty() and d_eh <= float(hero["atk_range"]) * 1.15 \
			and (allies_near >= enemies_near or float(eh["hp"]) / float(eh["max_hp"]) < 0.35 or hp > 0.7):
		return 9
	if not ah.is_empty() and ah["pos"].distance_to(hero["pos"]) < 12.0 \
			and ah["lane"] == hero["lane"]:
		var aeh: Dictionary = game.nearest_of_kind(ah, "hero", true)
		if not aeh.is_empty() and ah["pos"].distance_to(aeh["pos"]) <= 6.0 \
				and float(ah["hp"]) / float(ah["max_hp"]) < 0.6 and hp > 0.55 \
				and allies_near >= enemies_near:
			if aeh["pos"].distance_to(hero["pos"]) <= float(hero["atk_range"]):
				return 9
			return game.move_action_toward(hero, aeh["pos"])

	var last := last_hit_target(game, hero)
	if not last.is_empty():
		return 10

	var et: Dictionary = game.nearest_of_kind(hero, "tower", true)
	if not et.is_empty():
		var d_et: float = et["pos"].distance_to(hero["pos"])
		if d_et <= float(hero["atk_range"]):
			var own_near := own_minions_near_tower(game, hero, et)
			if own_near >= 2 or (enemies_near == 0 and own_near >= 1):
				return 11
			return game.move_action_toward(hero, lane_point_behind(game, et, float(et["atk_range"]) + 3.0))
		if d_et < float(et["atk_range"]) + 2.0 and own_minions_near_tower(game, hero, et) < 2:
			return game.move_action_toward(hero, lane_point_behind(game, et, float(et["atk_range"]) + 3.0))

	var front := lane_front(game, hero)
	if not front.is_empty() and front["pos"].distance_to(hero["pos"]) > 3.0:
		return game.move_action_toward(hero, front["pos"])

	var pts := lane_points(game, hero)
	var target: Vector2 = pts[0]
	for p in pts:
		if p.distance_to(hero["pos"]) < target.distance_to(hero["pos"]):
			target = p
	if target.distance_to(hero["pos"]) < 2.0:
		var idx := pts.find(target)
		target = pts[mini(idx + 1, pts.size() - 1)]
	return game.move_action_toward(hero, target)

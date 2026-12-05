class_name Features
## Кодирование наблюдения — ПОЛНОСТЬЮ повторяет mobai/features.py (48 значений).
## Порядок критичен: модель обучена на Python-версии.

const OBS_DIM := 48
const ROLE_NAMES := ["tank", "mage", "marksman", "assassin", "support"]


static func _slot(game: Sim, target: Dictionary, hero: Dictionary) -> Array:
	if target.is_empty():
		return [0.0, 0.0, 0.0, 0.0, 0.0]
	var d: float = target["pos"].distance_to(hero["pos"])
	return [
		1.0,
		minf(d / 50.0, 2.0),
		(target["pos"].x - hero["pos"].x) / float(game.R["map_size"]),
		(target["pos"].y - hero["pos"].y) / float(game.R["map_size"]),
		float(target["hp"]) / float(target["max_hp"]),
	]


static func encode(game: Sim, hero: Dictionary) -> PackedFloat32Array:
	var map_size: float = float(game.R["map_size"])
	var enemies_alive: int = game.alive_heroes("red" if hero["team"] == "blue" else "blue").size()
	var allies_alive: int = game.alive_heroes(hero["team"]).size()
	var enemy_minions := 0
	var ally_minions := 0
	for m in game.minions:
		if not game.is_alive(m):
			continue
		if m["team"] == hero["team"]:
			ally_minions += 1
		else:
			enemy_minions += 1

	var eh: Dictionary = game.nearest_of_kind(hero, "hero", true)
	var em: Dictionary = game.nearest_of_kind(hero, "minion", true)
	var et: Dictionary = game.nearest_of_kind(hero, "tower", true)
	var ah: Dictionary = game.nearest_of_kind(hero, "hero", false)

	var near_enemy_towers := 0
	var near_own_towers := 0
	for t in game.towers:
		if not game.is_alive(t):
			continue
		if t["pos"].distance_to(hero["pos"]) >= 10.0:
			continue
		if t["team"] == hero["team"]:
			near_own_towers += 1
		else:
			near_enemy_towers += 1

	var obs: Array = []
	obs += [hero["pos"].x / map_size, hero["pos"].y / map_size,
			float(hero["hp"]) / float(hero["max_hp"]),
			float(hero["mana"]) / maxf(1.0, float(hero["max_mana"])),
			float(hero["level"]) / float(game.R["level_max"]),
			minf(float(hero["gold"]) / 3000.0, 2.0),
			1.0 if game.is_alive(hero) else 0.0]
	obs += _slot(game, eh, hero)
	obs += _slot(game, em, hero)
	obs += _slot(game, et, hero)
	obs += _slot(game, ah, hero)
	obs += [float(enemies_alive) / 5.0, float(allies_alive) / 5.0,
			float(enemy_minions) / 10.0, float(ally_minions) / 10.0,
			float(near_enemy_towers) / 3.0, float(near_own_towers) / 3.0]
	obs += [float(game.tick) / float(game.episode_ticks),
			1.0 if int(hero["skill_cd"]) == 0 else 0.0,
			1.0 if hero["pos"].distance_to(game.bases[hero["team"]]) < 8.0 else 0.0,
			1.0 if hero["pos"].distance_to(game.enemy_base(hero["team"])) < 20.0 else 0.0,
			1.0 if float(hero["hp"]) / float(hero["max_hp"]) < 0.35 else 0.0,
			1.0 if int(hero["recall_left"]) > 0 else 0.0]
	for r in ROLE_NAMES:
		obs.append(1.0 if hero["role"] == r else 0.0)
	while obs.size() < OBS_DIM:
		obs.append(0.0)
	var packed := PackedFloat32Array()
	packed.resize(OBS_DIM)
	for i in range(OBS_DIM):
		packed[i] = float(obs[i])
	return packed

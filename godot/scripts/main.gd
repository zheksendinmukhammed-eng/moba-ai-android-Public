extends Node2D
## Главный сценарий: MOBA-симуляция, тач-управление, русский интерфейс,
## три режима управления героем: игрок / встроенный ИИ (эксперт) / ИИ-сервер (Termux).

const TICK_HZ := 10.0
const SCALE := 6.2
const ORIGIN := Vector2(40, 70)

var rules: Dictionary = {}
var sim := Sim.new()
var net_ai := NetAI.new()
var ai_enabled := false
var use_net_ai := false
var net_requested := false
var game_over := false
var message := ""
var acc := 0.0
var pending_action := -1
var joystick_active := false
var joystick_center := Vector2(150.0, 590.0)
var joystick_vec := Vector2.ZERO
var touch_id := -1
var reward_total := 0.0

var buttons: Array = []

const ACTION_NAMES := ["Стоять", "Восток", "Северо-восток", "Север", "Северо-запад",
	"Запад", "Юго-запад", "Юг", "Юго-восток", "Атаковать героя", "Добить крипа",
	"Атаковать башню", "Отступить", "Умение", "Купить предмет", "Возврат на базу"]

const COL_BLUE := Color("3b82f6")
const COL_RED := Color("ef4444")
const COL_BG := Color("0d1117")
const COL_MAP := Color("161b22")
const COL_LANE := Color("30363d")
const COL_UI := Color("f0f6fc")
const COL_GOLD := Color("facc15")
const COL_GREEN := Color("22c55e")


func _ready() -> void:
	var file := FileAccess.open("res://config/game_rules.json", FileAccess.READ)
	if file == null:
		push_error("Не найден config/game_rules.json")
		return
	rules = JSON.parse_string(file.get_as_text())
	_start_game()
	_setup_buttons()
	net_ai.configure("127.0.0.1", 8765)


func _start_game() -> void:
	sim.setup(rules, 3, -1)
	game_over = false
	message = ""
	reward_total = 0.0
	pending_action = -1


func _setup_buttons() -> void:
	buttons = [
		{"rect": Rect2(1030, 80, 210, 74), "label": "Атака героя", "action": 9, "color": COL_RED},
		{"rect": Rect2(1030, 166, 210, 74), "label": "Добить крипа", "action": 10, "color": Color("8b5cf6")},
		{"rect": Rect2(1030, 252, 210, 74), "label": "Башня", "action": 11, "color": Color("f97316")},
		{"rect": Rect2(1030, 338, 210, 74), "label": "Умение", "action": 13, "color": Color("06b6d4")},
		{"rect": Rect2(1030, 424, 210, 74), "label": "Купить", "action": 14, "color": COL_GOLD},
		{"rect": Rect2(1030, 510, 210, 74), "label": "Отступить", "action": 12, "color": Color("10b981")},
		{"rect": Rect2(1030, 596, 210, 74), "label": "Возврат", "action": 15, "color": Color("94a3b8")},
		{"rect": Rect2(790, 620, 220, 60), "label": "", "action": -100, "color": Color("1f2937")},
	]


func _process(delta: float) -> void:
	acc += delta
	var step_time := 1.0 / TICK_HZ
	while acc >= step_time:
		acc -= step_time
		_game_tick()


func _game_tick() -> void:
	if game_over:
		return
	var action := 0
	if ai_enabled:
		if use_net_ai:
			if not net_ai.is_connected_to_server():
				net_ai.start()
				message = "Подключение к ИИ-серверу (Termux)..."
			else:
				if not net_requested:
					net_ai.request_action(Features.encode(sim, sim.ai_hero))
					net_requested = true
				var act := net_ai.poll_response()
				if act >= 0:
					action = act
					net_requested = false
					message = "ИИ-сервер: %s" % ACTION_NAMES[act]
		else:
			action = Expert.decide(sim, sim.ai_hero)
	else:
		if pending_action >= 0:
			action = pending_action
		elif joystick_active and joystick_vec.length() > 12.0:
			action = sim.dir_to_action(joystick_vec)
	pending_action = -1
	sim.step(action)
	reward_total += sim.pop_reward()
	if sim.done:
		game_over = true
		match sim.winner:
			"blue":
				message = "ПОБЕДА! Ваша команда уничтожила базу."
			"red":
				message = "Поражение. Ваша база разрушена."
			_:
				message = "Ничья по времени."
	queue_redraw()


func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		var pos: Vector2 = event.position
		if event.pressed:
			if _handle_button_press(pos):
				return
			if _handle_special_buttons(pos):
				return
			if pos.distance_to(joystick_center) < 110.0:
				joystick_active = true
				touch_id = event.index
				joystick_vec = pos - joystick_center
		else:
			if event.index == touch_id:
				joystick_active = false
				joystick_vec = Vector2.ZERO
				touch_id = -1
	elif event is InputEventScreenDrag and joystick_active and event.index == touch_id:
		joystick_vec = event.position - joystick_center


func _handle_button_press(pos: Vector2) -> bool:
	for b in buttons:
		if b["label"] != "" and (b["rect"] as Rect2).has_point(pos):
			if ai_enabled:
				message = "ИИ управляет героем. Выключите ИИ, чтобы играть."
			else:
				pending_action = int(b["action"])
			return true
	return false


func _handle_special_buttons(pos: Vector2) -> bool:
	var ai_btn := Rect2(790, 620, 220, 60)
	if ai_btn.has_point(pos):
		ai_enabled = not ai_enabled
		net_requested = false
		message = "Режим: %s" % ("ИИ (сервер Termux)" if (ai_enabled and use_net_ai) else ("ИИ (эксперт)" if ai_enabled else "Игрок"))
		return true
	var mode_btn := Rect2(540, 620, 230, 60)
	if mode_btn.has_point(pos):
		use_net_ai = not use_net_ai
		message = "Источник ИИ: %s" % ("сервер Termux" if use_net_ai else "встроенный бот")
		return true
	var restart_btn := Rect2(40, 620, 200, 60)
	if restart_btn.has_point(pos):
		_start_game()
		return true
	return false


# ------------------------------------------------------------------ отрисовка
func _draw() -> void:
	draw_rect(Rect2(Vector2.ZERO, Vector2(1280, 720)), COL_BG)
	draw_rect(Rect2(ORIGIN + Vector2(-10, -10), Vector2(100 * SCALE + 20, 100 * SCALE + 20)), COL_MAP)
	for lane_name in sim.lanes:
		var pts: Array = sim.lanes[lane_name]
		for i in range(pts.size() - 1):
			draw_line(_w2s(pts[i]), _w2s(pts[i + 1]), COL_LANE, 14.0)

	for t in sim.towers:
		if not sim.is_alive(t):
			continue
		var col := COL_BLUE if t["team"] == "blue" else COL_RED
		var size := 22.0 if t["is_base"] else 14.0
		var p := _w2s(t["pos"])
		draw_rect(Rect2(p - Vector2(size / 2, size / 2), Vector2(size, size)), col)
		draw_hp_bar(p + Vector2(-14, -size), 28.0, float(t["hp"]) / float(t["max_hp"]), col)

	for m in sim.minions:
		if not sim.is_alive(m):
			continue
		var col2 := COL_BLUE if m["team"] == "blue" else COL_RED
		draw_circle(_w2s(m["pos"]), 4.0 if not m["siege"] else 5.5, col2)

	for h in sim.heroes:
		if not sim.is_alive(h):
			continue
		var col3 := COL_BLUE if h["team"] == "blue" else COL_RED
		var p2 := _w2s(h["pos"])
		var is_ai: bool = h == sim.ai_hero
		draw_circle(p2, 11.0, col3)
		if is_ai:
			draw_arc(p2, 16.0, 0, TAU, 32, COL_GOLD, 3.0)
		draw_hp_bar(p2 + Vector2(-16, -20), 32.0, float(h["hp"]) / float(h["max_hp"]), col3)
		var font := ThemeDB.fallback_font
		draw_string(font, p2 + Vector2(-14, 28), "%d" % int(h["level"]), HORIZONTAL_ALIGNMENT_LEFT, -1, 13, COL_UI)

	_draw_minimap()
	_draw_hud()
	_draw_controls()


func _w2s(world: Vector2) -> Vector2:
	return ORIGIN + world * SCALE


func _draw_hp_bar(pos: Vector2, width: float, pct: float, col: Color) -> void:
	draw_rect(Rect2(pos, Vector2(width, 4)), Color(0.2, 0.2, 0.2))
	draw_rect(Rect2(pos, Vector2(width * clampf(pct, 0.0, 1.0), 4)), col)


func _draw_minimap() -> void:
	var mmap_origin := Vector2(700, 40)
	var mmap_size := 150.0
	var k := mmap_size / float(rules["map_size"])
	draw_rect(Rect2(mmap_origin - Vector2(4, 4), Vector2(mmap_size + 8, mmap_size + 8)), Color(0, 0, 0, 0.6))
	for lane_name in sim.lanes:
		var pts: Array = sim.lanes[lane_name]
		for i in range(pts.size() - 1):
			draw_line(mmap_origin + pts[i] * k, mmap_origin + pts[i + 1] * k, COL_LANE, 3.0)
	for t in sim.towers:
		if sim.is_alive(t):
			draw_rect(Rect2(mmap_origin + t["pos"] * k - Vector2(2, 2), Vector2(4, 4)),
					COL_BLUE if t["team"] == "blue" else COL_RED)
	for h in sim.heroes:
		if sim.is_alive(h):
			draw_circle(mmap_origin + h["pos"] * k, 2.5,
					COL_GOLD if h == sim.ai_hero else (COL_BLUE if h["team"] == "blue" else COL_RED))
	draw_rect(Rect2(mmap_origin + sim.ai_hero["pos"] * k - Vector2(4, 4), Vector2(8, 8)), COL_GOLD, false, 1.5)


func _draw_hud() -> void:
	var font := ThemeDB.fallback_font
	var hero: Dictionary = sim.ai_hero
	draw_string(font, Vector2(40, 30), "MOBA AI — симулятор (без автопилота для MLBB)",
			HORIZONTAL_ALIGNMENT_LEFT, -1, 20, COL_UI)
	var role_ru := {"tank": "Танк", "mage": "Маг", "marksman": "Стрелок",
					"assassin": "Убийца", "support": "Поддержка"}
	var info := "Ваш герой: %s | Ур. %d | HP %d/%d | Мана %d | Золото %d | Убийств %d | Смертей %d" % [
		role_ru[hero["role"]], int(hero["level"]), int(hero["hp"]), int(hero["max_hp"]),
		int(hero["mana"]), int(hero["gold"]), int(hero["kills"]), int(hero["deaths"]),
	]
	draw_string(font, Vector2(700, 30), info, HORIZONTAL_ALIGNMENT_LEFT, -1, 15, COL_UI)
	var minute := sim.tick / 600
	var second := (sim.tick % 600) / 10
	draw_string(font, Vector2(40, 56), "Время: %02d:%02d | Волна: %d | Награда ИИ: %.2f" %
			[minute, second, sim.wave_count, reward_total], HORIZONTAL_ALIGNMENT_LEFT, -1, 15, Color("8b949e"))
	var items: Array = hero["items"]
	draw_string(font, Vector2(700, 56), "Предметы: %s" % (", ".join(items) if not items.is_empty() else "нет"),
			HORIZONTAL_ALIGNMENT_LEFT, -1, 13, COL_GOLD)
	if message != "":
		draw_string(font, Vector2(40, 640), message, HORIZONTAL_ALIGNMENT_LEFT, -1, 16,
				COL_GREEN if game_over else Color("fbbf24"))
	if game_over:
		draw_rect(Rect2(Vector2(340, 280), Vector2(600, 140)), Color(0, 0, 0, 0.75))
		draw_string(font, Vector2(380, 340), message, HORIZONTAL_ALIGNMENT_LEFT, -1, 26,
				COL_GOLD if sim.winner == "blue" else COL_UI)
		draw_string(font, Vector2(380, 385), "Нажмите «Заново» (слева внизу), чтобы сыграть ещё раз.",
				HORIZONTAL_ALIGNMENT_LEFT, -1, 16, Color("8b949e"))


func _draw_controls() -> void:
	var font := ThemeDB.fallback_font
	for b in buttons:
		if b["label"] == "":
			continue
		var rect: Rect2 = b["rect"]
		var disabled: bool = ai_enabled
		var col: Color = b["color"]
		col.a = 0.55 if disabled else 0.9
		draw_rect(rect, col, true)
		draw_rect(rect, COL_UI, false, 1.5)
		draw_string(font, rect.position + Vector2(14, rect.size.y / 2 + 7), b["label"],
				HORIZONTAL_ALIGNMENT_LEFT, -1, 17, COL_UI if not disabled else Color(0.7, 0.7, 0.7))

	draw_circle(joystick_center, 90.0, Color(1, 1, 1, 0.06))
	draw_circle(joystick_center, 90.0, Color(1, 1, 1, 0.25), false, 2.0)
	var knob := joystick_center + joystick_vec.limit_length(70.0)
	draw_circle(knob, 34.0, Color(1, 1, 1, 0.22))

	var ai_col := COL_GREEN if ai_enabled else Color("374151")
	var ai_rect := Rect2(790, 620, 220, 60)
	draw_rect(ai_rect, ai_col, true)
	draw_rect(ai_rect, COL_UI, false, 1.5)
	draw_string(font, ai_rect.position + Vector2(30, 38),
			"ИИ: %s" % ("ВКЛ" if ai_enabled else "выкл"), HORIZONTAL_ALIGNMENT_LEFT, -1, 18, COL_UI)

	var mode_rect := Rect2(540, 620, 230, 60)
	draw_rect(mode_rect, Color("1f2937"), true)
	draw_rect(mode_rect, COL_UI, false, 1.5)
	draw_string(font, mode_rect.position + Vector2(18, 38),
			"ИИ из: %s" % ("Termux" if use_net_ai else "бота"), HORIZONTAL_ALIGNMENT_LEFT, -1, 16, COL_UI)

	var restart_rect := Rect2(40, 620, 200, 60)
	draw_rect(restart_rect, Color("1f2937"), true)
	draw_rect(restart_rect, COL_UI, false, 1.5)
	draw_string(font, restart_rect.position + Vector2(55, 38), "Заново",
			HORIZONTAL_ALIGNMENT_LEFT, -1, 18, COL_UI)

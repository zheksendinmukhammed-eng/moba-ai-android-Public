class_name NetAI
## TCP-мост к ИИ-серверу (Termux: python -m mobai.server).
## Протокол: JSON {"obs": [...]} -> ответ {"action": int}. Только 127.0.0.1.

signal connected
signal failed(reason: String)

var _peer := StreamPeerTCP.new()
var _host := "127.0.0.1"
var _port := 8765
var _pending_obs := PackedFloat32Array()
var _has_request := false
var last_action := -1
var last_error := ""


func configure(host: String, port: int) -> void:
	_host = host
	_port = port


func start() -> bool:
	_peer.close()
	var err := _peer.connect_to_host(_host, _port)
	if err != OK:
		last_error = "не удалось начать соединение с %s:%d" % [_host, _port]
		return false
	return true


func is_connected_to_server() -> bool:
	return _peer.get_status() == StreamPeerTCP.STATUS_CONNECTED


func stop() -> void:
	_peer.close()


func request_action(obs: PackedFloat32Array) -> void:
	_pending_obs = obs
	_has_request = true


func poll_response() -> int:
	_peer.poll()
	var status := _peer.get_status()
	if status == StreamPeerTCP.STATUS_ERROR or status == StreamPeerTCP.STATUS_NONE:
		last_error = "сервер недоступен (%s:%d). Запустите в Termux: python -m mobai.server" % [_host, _port]
		return -1
	if status == StreamPeerTCP.STATUS_CONNECTED:
		if _has_request:
			var obs_arr: Array = []
			for v in _pending_obs:
				obs_arr.append(v)
			var req := JSON.stringify({"obs": obs_arr, "mode": "greedy"})
			_peer.put_data((req + "\n").to_utf8_buffer())
			_has_request = false
		var available := _peer.get_available_bytes()
		if available > 0:
			var result := _peer.get_data(available)
			var data: PackedByteArray = result[1]
			var text := data.get_string_from_utf8()
			for line in text.split("\n"):
				if line.strip_edges() == "":
					continue
				var parsed = JSON.parse_string(line)
				if parsed is Dictionary and parsed.has("action"):
					last_action = int(parsed["action"])
					return last_action
				elif parsed is Dictionary and parsed.has("error"):
					last_error = String(parsed["error"])
	return -1

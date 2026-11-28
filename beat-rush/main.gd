extends Node3D
var player := AudioStreamPlayer.new()
var picker := FileDialog.new()
var hud := Label.new()
var ship: MeshInstance3D
var analyzer: AudioEffectSpectrumAnalyzerInstance
var average := 0.01
var last_beat := -1.0
var targets: Array[MeshInstance3D] = []
var lane := 0
var score := 0
var pulse := 0.0
var visual_time := 0.0
var rails: Array[MeshInstance3D] = []
var gates: Array[Node3D] = []
var beat_times: Array = []
var beat_index := 0
var bpm := 0.0
var combo := 0
var misses := 0
func _ready():
	var bus := AudioServer.bus_count
	AudioServer.add_bus()
	AudioServer.set_bus_name(bus, "Music")
	AudioServer.add_bus_effect(bus, AudioEffectSpectrumAnalyzer.new())
	player.bus = "Music"
	add_child(player)
	analyzer = AudioServer.get_bus_effect_instance(bus, 0)
	var camera := Camera3D.new()
	add_child(camera)
	camera.position = Vector3(0, 7, 9)
	camera.look_at(Vector3(0, 0, -8))
	var light := DirectionalLight3D.new()
	add_child(light)
	light.rotation_degrees = Vector3(-55, -25, 0)
	var world := WorldEnvironment.new()
	var env := Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.background_color = Color(0.008, 0.012, 0.035)
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color(0.35, 0.48, 0.8)
	env.ambient_light_energy = 0.65
	world.environment = env
	add_child(world)
	ship = cube(Vector3(0, 0.6, 0), Vector3(0.55, 0.24, 1.65), Color(0.08, 0.8, 1.0))
	for side in [-1, 1]:
		var wing := cube(Vector3.ZERO, Vector3(0.65, 0.12, 0.95), Color(0.12, 0.22, 0.48))
		wing.reparent(ship, false)
		wing.position = Vector3(side * 0.48, -0.02, 0.22)
		wing.rotation_degrees.y = side * 24
		var engine := cube(Vector3.ZERO, Vector3(0.16, 0.14, 0.55), Color(0.2, 0.95, 1))
		engine.reparent(ship, false)
		engine.position = Vector3(side * 0.3, 0.02, 0.82)
	var canopy := cube(Vector3.ZERO, Vector3(0.28, 0.19, 0.62), Color(0.6, 0.25, 1))
	canopy.reparent(ship, false)
	canopy.position = Vector3(0, 0.19, -0.15)
	for i in range(6):
		rails.append(cube(Vector3(i * 2 - 5, 0.02, -20), Vector3(0.035, 0.035, 60), Color(0.1, 0.65, 1)))
	for i in range(12):
		var gate := Node3D.new()
		add_child(gate)
		gate.position.z = -i * 5.0
		for side in [-1, 1]:
			var pillar := cube(Vector3.ZERO, Vector3(0.12, 3.8, 0.12), Color(0.55, 0.12, 0.95))
			pillar.reparent(gate, false)
			pillar.position = Vector3(side * 5.5, 1.9, 0)
		var beam := cube(Vector3.ZERO, Vector3(11.1, 0.09, 0.09), Color(0.25, 0.3, 0.85))
		beam.reparent(gate, false)
		beam.position.y = 3.8
		gates.append(gate)
	for i in range(-2, 3):
		cube(Vector3(i * 2, -0.15, -20), Vector3(1.9, 0.2, 60), Color(0.05, 0.08, 0.15))
	var ui := CanvasLayer.new()
	add_child(ui)
	ui.add_child(hud)
	hud.position = Vector2(20, 20)
	hud.add_theme_font_size_override("font_size", 24)
	hud.text = "BEAT//RUSH • Выберите музыку"
	var button := Button.new()
	ui.add_child(button)
	button.text = "Импорт музыки"
	button.position = Vector2(20, 65)
	button.pressed.connect(func(): picker.popup_centered_ratio(0.8))
	ui.add_child(picker)
	picker.access = FileDialog.ACCESS_FILESYSTEM
	picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	picker.use_native_dialog = true
	picker.filters = PackedStringArray(["*.mp3 ; MP3", "*.ogg ; OGG", "*.wav ; WAV"])
	picker.file_selected.connect(load_song)
	for i in range(2):
		var b := Button.new()
		ui.add_child(b)
		b.text = "Влево" if i == 0 else "Вправо"
		b.position = Vector2(25 if i == 0 else 780, 440)
		b.size = Vector2(150, 75)
		var direction := -1 if i == 0 else 1
		b.pressed.connect(func(): lane = clampi(lane + direction, -2, 2))
func cube(pos: Vector3, dimensions: Vector3, color: Color) -> MeshInstance3D:
	var node := MeshInstance3D.new()
	var mesh := BoxMesh.new()
	mesh.size = dimensions
	node.mesh = mesh
	var mat := StandardMaterial3D.new()
	mat.albedo_color = color
	mat.emission_enabled = true
	mat.emission = color
	mat.emission_energy_multiplier = 0.5
	node.material_override = mat
	add_child(node)
	node.position = pos
	return node
func load_song(path: String):
	var stream: AudioStream
	match path.get_extension().to_lower():
		"mp3": stream = AudioStreamMP3.load_from_file(path)
		"ogg": stream = AudioStreamOggVorbis.load_from_file(path)
		"wav": stream = AudioStreamWAV.load_from_file(path)
	if stream == null:
		hud.text = "Не удалось открыть аудио"
		return
	for target in targets:
		target.queue_free()
	targets.clear()
	score = 0
	combo = 0
	misses = 0
	beat_times.clear()
	beat_index = 0
	bpm = 0.0
	if stream is AudioStreamWAV:
		var wav := stream as AudioStreamWAV
		var pcm := PackedFloat32Array()
		var channels := 2 if wav.stereo else 1
		var bytes := wav.data
		if wav.format == AudioStreamWAV.FORMAT_16_BITS:
			for i in range(0, bytes.size() - channels * 2 + 1, channels * 2):
				var value := 0.0
				for c in range(channels):
					value += bytes.decode_s16(i + c * 2) / 32768.0
				pcm.append(value / channels)
		elif wav.format == AudioStreamWAV.FORMAT_8_BITS:
			for i in range(0, bytes.size() - channels + 1, channels):
				var value := 0.0
				for c in range(channels):
					value += bytes.decode_s8(i + c) / 128.0
				pcm.append(value / channels)
		var map := BeatMap.analyze(pcm, wav.mix_rate)
		beat_times = map["beats"]
		bpm = map["bpm"]
	last_beat = -1.0
	average = 0.01
	player.stream = stream
	player.play()
func _process(delta: float):
	visual_time += delta
	for gate in gates:
		gate.position.z += delta * (18.0 if player.playing else 2.0)
		if gate.position.z > 8.0:
			gate.position.z -= 60.0
	for rail in rails:
		var material := rail.material_override as StandardMaterial3D
		material.emission_energy_multiplier = 0.8 + pulse * 2.0
	ship.rotation_degrees.z = clampf((ship.position.x - lane * 2.0) * 12.0, -25.0, 25.0)
	ship.position.y = 0.6 + sin(visual_time * 4.0) * 0.035
	ship.position.x = lerpf(ship.position.x, lane * 2.0, minf(delta * 14, 1))
	if not player.playing:
		return
	var t := maxf(0.0, player.get_playback_position() + AudioServer.get_time_since_last_mix() - AudioServer.get_output_latency())
	while beat_index < beat_times.size() and float(beat_times[beat_index]) <= t + 1.33:
		var hit := float(beat_times[beat_index])
		var target := cube(Vector3(randi_range(-2, 2) * 2, 0.5, (t - hit) * 18), Vector3(0.8, 1, 0.8), Color.MAGENTA)
		target.set_meta("hit", hit)
		targets.append(target)
		beat_index += 1
	var bass := analyzer.get_magnitude_for_frequency_range(35, 180).length()
	average = lerpf(average, bass, minf(delta * 2, 1))
	if beat_times.is_empty() and bass > maxf(average * 1.65, 0.008) and t - last_beat > 0.22:
		last_beat = t
		pulse = 1.0
		targets.append(cube(Vector3(randi_range(-2, 2) * 2, 0.5, -24), Vector3(0.8, 1, 0.8), Color.MAGENTA))
	pulse = move_toward(pulse, 0, delta * 4)
	ship.scale = Vector3.ONE * (1 + pulse * 0.2)
	for j in range(targets.size() - 1, -1, -1):
		var target := targets[j]
		if target.has_meta("hit"):
			target.position.z = (t - float(target.get_meta("hit"))) * 18
		else:
			target.position.z += delta * 18
		if target.position.z >= 0:
			if absf(target.position.x - ship.position.x) < 0.9:
				combo += 1
				score += 100 + mini(combo, 20) * 10
				pulse = 1.0
			else:
				combo = 0
				misses += 1
			target.queue_free()
			targets.remove_at(j)
	hud.text = "Очки: %d  |  Комбо: %d  |  Промахи: %d  |  BPM: %.0f" % [score, combo, misses, bpm]

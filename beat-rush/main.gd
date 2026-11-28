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
	ship = cube(Vector3(0, 0.6, 0), Vector3(0.8, 0.6, 1.4), Color.CYAN)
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
	last_beat = -1.0
	average = 0.01
	player.stream = stream
	player.play()
func _process(delta: float):
	ship.position.x = lerpf(ship.position.x, lane * 2.0, minf(delta * 14, 1))
	if not player.playing:
		return
	var t := player.get_playback_position()
	var bass := analyzer.get_magnitude_for_frequency_range(35, 180).length()
	average = lerpf(average, bass, minf(delta * 2, 1))
	if bass > maxf(average * 1.65, 0.008) and t - last_beat > 0.22:
		last_beat = t
		pulse = 1.0
		targets.append(cube(Vector3(randi_range(-2, 2) * 2, 0.5, -24), Vector3(0.8, 1, 0.8), Color.MAGENTA))
	pulse = move_toward(pulse, 0, delta * 4)
	ship.scale = Vector3.ONE * (1 + pulse * 0.2)
	for j in range(targets.size() - 1, -1, -1):
		var target := targets[j]
		target.position.z += delta * 18
		if target.position.z >= 0:
			if absf(target.position.x - ship.position.x) < 0.9:
				score += 100
			target.queue_free()
			targets.remove_at(j)
	hud.text = "BEAT//RUSH   |   Очки: %d   |   %02d:%02d" % [score, int(t) / 60, int(t) % 60]

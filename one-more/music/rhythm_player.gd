extends Node
signal beat
var player := AudioStreamPlayer.new()
var picker := FileDialog.new()
var status := Label.new()
var analyzer: AudioEffectSpectrumAnalyzerInstance
var baseline := 0.01
var last := -1.0
var strength := 0.0
var active := false
func _ready() -> void:
	var bus := AudioServer.bus_count
	AudioServer.add_bus()
	AudioServer.set_bus_name(bus, "RhythmMusic")
	AudioServer.add_bus_effect(bus, AudioEffectSpectrumAnalyzer.new())
	player.bus = "RhythmMusic"
	player.volume_db = -12
	add_child(player)
	analyzer = AudioServer.get_bus_effect_instance(bus, 0)
	add_child(picker)
	picker.access = FileDialog.ACCESS_FILESYSTEM
	picker.file_mode = FileDialog.FILE_MODE_OPEN_FILE
	picker.use_native_dialog = true
	picker.filters = PackedStringArray(["*.mp3 ; MP3", "*.ogg ; OGG", "*.wav ; WAV"])
	picker.file_selected.connect(load_song)
func build_controls(parent: Control) -> void:
	var button := Button.new()
	button.text = "Выбрать музыку"
	parent.add_child(button)
	button.pressed.connect(func(): picker.popup_centered_ratio(0.85))
	var stop := Button.new()
	stop.text = "Отключить музыку"
	parent.add_child(stop)
	stop.pressed.connect(func(): player.stop(); active = false; strength = 0.0; status.text = "Музыка отключена")
	parent.add_child(status)
	status.text = "Музыкальный режим выключен"
func load_song(path: String) -> void:
	var stream: AudioStream
	match path.get_extension().to_lower():
		"mp3": stream = AudioStreamMP3.load_from_file(path)
		"ogg": stream = AudioStreamOggVorbis.load_from_file(path)
		"wav": stream = AudioStreamWAV.load_from_file(path)
	if stream == null:
		status.text = "Не удалось открыть файл"
		return
	player.stream = stream
	baseline = 0.01
	last = -1.0
	active = true
	player.play()
	status.text = path.get_file().left(48)
func tick(dt: float, combat: bool) -> void:
	strength = move_toward(strength, 0.0, dt * 3.5)
	if not active:
		return
	if not player.playing:
		active = false
		return
	player.stream_paused = not combat
	if not combat or analyzer == null:
		return
	var t := player.get_playback_position()
	var bass := analyzer.get_magnitude_for_frequency_range(35, 180).length()
	baseline = lerpf(baseline, bass, minf(dt * 2.0, 1.0))
	if bass > maxf(baseline * 1.65, 0.008) and t - last > 0.25:
		last = t
		strength = 1.0
		beat.emit()

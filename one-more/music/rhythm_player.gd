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
var song_hue := 0.55
var song_title := ""
var energy := 0.0
var high := 0.0
var beat_count := 0
var beat_window := 0.0
var interval := 0.5
var next_beat := -1.0
var confidence := 0
var clock := 0.0
var playlist := PackedStringArray()
var track_index := 0
var mood_energy := 0.0
var mood_brightness := 0.0
var mood_hue := 0.55
var mood_time := 0.0
var bands := PackedFloat32Array()
func next_track() -> void:
	if playlist.is_empty():
		return
	track_index = (track_index + 1) % playlist.size()
	load_song(playlist[track_index])
	save_playlist()
func select_tracks(paths: PackedStringArray) -> void:
	if paths.is_empty():
		return
	playlist = paths
	track_index = 0
	load_song(playlist[0])
	save_playlist()
func _ready() -> void:
	var bus := AudioServer.bus_count
	AudioServer.add_bus()
	AudioServer.set_bus_name(bus, "RhythmMusic")
	AudioServer.add_bus_effect(bus, AudioEffectSpectrumAnalyzer.new())
	player.bus = "RhythmMusic"
	player.volume_db = -12
	add_child(player)
	analyzer = AudioServer.get_bus_effect_instance(bus, 0) as AudioEffectSpectrumAnalyzerInstance
	bands.resize(24)
	player.finished.connect(next_track)
	add_child(picker)
	picker.access = FileDialog.ACCESS_FILESYSTEM
	picker.file_mode = FileDialog.FILE_MODE_OPEN_FILES
	picker.use_native_dialog = true
	picker.filters = PackedStringArray(["*.mp3 ; MP3", "*.ogg ; OGG", "*.wav ; WAV"])
	picker.files_selected.connect(select_tracks)
	call_deferred("restore_playlist")
func build_controls(parent: Control) -> void:
	var button := Button.new()
	button.text = "Выбрать песни / плейлист"
	parent.add_child(button)
	button.pressed.connect(func(): picker.popup_centered_ratio(0.85))
	var next := Button.new()
	next.text = "Следующая песня"
	parent.add_child(next)
	next.pressed.connect(next_track)
	var stop := Button.new()
	stop.text = "Отключить музыку"
	parent.add_child(stop)
	stop.pressed.connect(func(): playlist.clear(); player.stop(); active = false; strength = 0.0; status.text = "Музыка отключена"; save_playlist())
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
	song_title = path.get_file().get_basename()
	song_hue = float(posmod(song_title.to_lower().hash(), 360)) / 360.0
	mood_hue = song_hue
	mood_time = 0.0
	mood_energy = 0.0
	mood_brightness = 0.0
	player.stream = stream
	baseline = 0.01
	clock = 0.0
	strength = 0.0
	beat_window = 0.0
	bands.fill(0.0)
	last = -1.0
	beat_count = 0
	confidence = 0
	next_beat = -1.0
	energy = 0.0
	active = true
	player.play()
	status.text = path.get_file().left(48)
func tick(dt: float, combat: bool) -> void:
	strength = move_toward(strength, 0.0, dt * 3.5)
	beat_window = maxf(0.0, beat_window - dt)
	energy = move_toward(energy, 0.0, dt * 0.25)
	high = move_toward(high, 0.0, dt * 3.0)
	if not active:
		return
	if not player.playing:
		active = false
		return
	player.stream_paused = false
	if analyzer == null:
		return
	var t := maxf(0.0, player.get_playback_position() + AudioServer.get_time_since_last_mix() - AudioServer.get_output_latency())
	clock = t
	for i in range(24):
		var low := 40.0 * pow(300.0, float(i) / 24.0)
		var upper := 40.0 * pow(300.0, float(i + 1) / 24.0)
		var magnitude := analyzer.get_magnitude_for_frequency_range(low, upper).length()
		bands[i] = lerpf(bands[i], clampf(sqrt(magnitude) * 2.5, 0.0, 1.0), minf(dt * 14.0, 1.0))
	var bass := analyzer.get_magnitude_for_frequency_range(35, 180).length()
	energy = lerpf(energy, clampf(bass / maxf(baseline * 2.0, 0.008), 0.0, 1.0), minf(dt * 2.0, 1.0))
	high = clampf(analyzer.get_magnitude_for_frequency_range(2000, 8000).length() * 12.0, 0.0, 1.0)
	mood_time += dt
	mood_energy = lerpf(mood_energy, energy, minf(dt * 0.15, 1.0))
	mood_brightness = lerpf(mood_brightness, high, minf(dt * 0.15, 1.0))
	if mood_time > 5.0:
		var target := fposmod(0.62 - mood_energy * 0.48 + mood_brightness * 0.22, 1.0)
		mood_hue = fposmod(mood_hue + wrapf(target - mood_hue, -0.5, 0.5) * minf(dt * 0.08, 1.0), 1.0)
	baseline = lerpf(baseline, bass, minf(dt * 2.0, 1.0))
	if bass > maxf(baseline * 1.65, 0.008) and t - last > 0.25:
		if last >= 0.0:
			var gap := t - last
			if gap >= 0.28 and gap <= 1.0:
				interval = lerpf(interval, gap, 0.25)
				confidence = mini(confidence + 1, 8)
			else:
				confidence = maxi(confidence - 1, 0)
		last = t
		next_beat = t + interval
		strength = 1.0
		beat_window = 0.12
		beat_count += 1
		beat.emit()

func timing_delay(base: float) -> float:
	if not active or confidence < 3 or next_beat < clock:
		return base
	var target := next_beat
	while target < clock + base - 0.08:
		target += interval
	return clampf(target - clock, base * 0.8, base * 1.3)

func save_playlist() -> void:
	var cfg := ConfigFile.new()
	cfg.set_value("music", "tracks", playlist)
	cfg.set_value("music", "index", track_index)
	cfg.save("user://music_playlist.cfg")

func restore_playlist() -> void:
	var cfg := ConfigFile.new()
	if cfg.load("user://music_playlist.cfg") != OK:
		return
	var saved: PackedStringArray = cfg.get_value("music", "tracks", PackedStringArray())
	for path in saved:
		if FileAccess.file_exists(path):
			playlist.append(path)
	if playlist.is_empty():
		return
	track_index = clampi(int(cfg.get_value("music", "index", 0)), 0, playlist.size()-1)
	load_song(playlist[track_index])

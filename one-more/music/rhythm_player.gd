extends Node
signal beat

const BAND_COUNT := 24
const SAMPLE_PERIOD := 1.0 / 30.0
const PLAYLIST_PATH := "user://music_playlist.cfg"
const ANDROID_AUDIO_PERMISSION := "android.permission.READ_MEDIA_AUDIO"
const BUILTIN_TRACK := "res://assets/audio/vega-signal.ogg"

var player: AudioStreamPlayer
var picker: FileDialog
var status: Label
var bus_name: StringName
var gain := 1.0
var reactive: bool:
	get:
		return active and gain > 0.0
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
var band_edges := PackedFloat32Array()
var sample_elapsed := 0.0

func next_track() -> void:
	if playlist.is_empty():
		return
	play_from((track_index + 1) % playlist.size())

func select_tracks(paths: PackedStringArray) -> void:
	if paths.is_empty():
		return
	playlist = paths
	play_from(0)

func play_from(index: int) -> void:
	for offset in range(playlist.size()):
		var candidate := (index + offset) % playlist.size()
		if load_song(playlist[candidate]):
			track_index = candidate
			save_playlist()
			return
	clear_track()
	status.text = "Не удалось открыть ни одного трека"
	save_playlist()

func _ready() -> void:
	var bus := AudioServer.bus_count
	bus_name = StringName("RhythmMusic_" + str(get_instance_id()))
	AudioServer.add_bus()
	AudioServer.set_bus_name(bus, bus_name)
	AudioServer.add_bus_effect(bus, AudioEffectSpectrumAnalyzer.new())
	player = AudioStreamPlayer.new()
	player.bus = bus_name
	add_child(player)
	set_gain(gain)
	analyzer = AudioServer.get_bus_effect_instance(bus, 0) as AudioEffectSpectrumAnalyzerInstance
	bands.resize(BAND_COUNT)
	for i in range(BAND_COUNT + 1):
		band_edges.append(40.0 * pow(300.0, float(i) / BAND_COUNT))
	player.finished.connect(next_track)
	picker = FileDialog.new()
	add_child(picker)
	picker.access = FileDialog.ACCESS_FILESYSTEM
	picker.file_mode = FileDialog.FILE_MODE_OPEN_FILES
	picker.use_native_dialog = true
	picker.filters = PackedStringArray(["*.mp3 ; MP3 ; audio/mpeg", "*.ogg ; OGG ; audio/ogg", "*.wav ; WAV ; audio/wav"])
	picker.files_selected.connect(select_tracks)
	if OS.has_feature("android"):
		get_tree().on_request_permissions_result.connect(on_audio_permission)
	call_deferred("restore_playlist")

func _exit_tree() -> void:
	var bus := AudioServer.get_bus_index(bus_name)
	if bus >= 0:
		AudioServer.remove_bus(bus)

func build_controls(parent: Control) -> void:
	var builtin := Button.new()
	builtin.custom_minimum_size.y = 56
	builtin.add_theme_font_size_override("font_size", 22)
	builtin.text = "▶  СИГНАЛ ВЕГИ"
	parent.add_child(builtin)
	builtin.pressed.connect(func(): select_tracks(PackedStringArray([BUILTIN_TRACK])))
	var button := Button.new()
	button.custom_minimum_size.y = 56
	button.add_theme_font_size_override("font_size", 22)
	button.text = "Выбрать песни / плейлист"
	parent.add_child(button)
	button.pressed.connect(open_picker)
	var next := Button.new()
	next.custom_minimum_size.y = 56
	next.add_theme_font_size_override("font_size", 22)
	next.text = "Следующая песня"
	parent.add_child(next)
	next.pressed.connect(next_track)
	var stop := Button.new()
	stop.custom_minimum_size.y = 56
	stop.add_theme_font_size_override("font_size", 22)
	stop.text = "Отключить музыку"
	parent.add_child(stop)
	stop.pressed.connect(stop_playlist)
	status = Label.new()
	status.add_theme_font_size_override("font_size", 19)
	status.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	parent.add_child(status)
	status.text = "Музыкальный режим выключен"

func open_picker() -> void:
	if OS.has_feature("android") and not OS.request_permission(ANDROID_AUDIO_PERMISSION):
		status.text = "Разрешите доступ к аудиофайлам, чтобы выбрать треки"
		return
	picker.popup_centered_ratio(0.85)

func on_audio_permission(permission: String, granted: bool) -> void:
	if permission != ANDROID_AUDIO_PERMISSION:
		return
	if granted:
		picker.popup_centered_ratio(0.85)
	else:
		status.text = "Доступ к аудио закрыт. Проверьте разрешения ONE MORE в Android"

func set_gain(value: float) -> void:
	gain = clampf(value, 0.0, 1.0)
	if player != null:
		player.volume_db = -6.0 + linear_to_db(maxf(0.0001, gain))
		player.stream_paused = gain <= 0.0

func stop_playlist() -> void:
	playlist.clear()
	track_index = 0
	clear_track()
	status.text = "Музыка отключена"
	save_playlist()

func clear_track() -> void:
	active = false
	player.stop()
	player.stream = null
	song_title = ""
	reset_analysis()

func load_song(path: String) -> bool:
	var stream: AudioStream
	if path == BUILTIN_TRACK:
		stream = load(BUILTIN_TRACK) as AudioStream
	elif FileAccess.file_exists(path):
		match path.get_extension().to_lower():
			"mp3": stream = AudioStreamMP3.load_from_file(path)
			"ogg": stream = AudioStreamOggVorbis.load_from_file(path)
			"wav": stream = AudioStreamWAV.load_from_file(path)
	if stream == null:
		return false
	song_title = "Сигнал Веги" if path == BUILTIN_TRACK else path.get_file().get_basename()
	song_hue = float(posmod(song_title.to_lower().hash(), 360)) / 360.0
	mood_hue = song_hue
	player.stream = stream
	reset_analysis()
	active = true
	player.play()
	player.stream_paused = gain <= 0.0
	status.text = "Сейчас играет · " + song_title.left(64)
	return true

func reset_analysis() -> void:
	mood_time = 0.0
	mood_energy = 0.0
	mood_brightness = 0.0
	baseline = 0.01
	clock = 0.0
	strength = 0.0
	beat_window = 0.0
	sample_elapsed = 0.0
	bands.fill(0.0)
	last = -1.0
	beat_count = 0
	confidence = 0
	interval = 0.5
	next_beat = -1.0
	energy = 0.0
	high = 0.0

func tick(dt: float) -> void:
	strength = move_toward(strength, 0.0, dt * 3.5)
	beat_window = maxf(0.0, beat_window - dt)
	energy = move_toward(energy, 0.0, dt * 0.25)
	high = move_toward(high, 0.0, dt * 3.0)
	if not reactive or not player.playing or analyzer == null:
		return
	sample_elapsed += dt
	if sample_elapsed < SAMPLE_PERIOD:
		return
	var sample_dt := sample_elapsed
	sample_elapsed = 0.0
	var t := maxf(0.0, player.get_playback_position() + AudioServer.get_time_since_last_mix() - AudioServer.get_output_latency())
	clock = t
	for i in range(BAND_COUNT):
		var magnitude := analyzer.get_magnitude_for_frequency_range(band_edges[i], band_edges[i + 1]).length()
		bands[i] = lerpf(bands[i], clampf(sqrt(magnitude) * 2.5, 0.0, 1.0), minf(sample_dt * 14.0, 1.0))
	var bass := analyzer.get_magnitude_for_frequency_range(35, 180).length()
	energy = lerpf(energy, clampf(bass / maxf(baseline * 2.0, 0.008), 0.0, 1.0), minf(sample_dt * 2.0, 1.0))
	high = clampf(analyzer.get_magnitude_for_frequency_range(2000, 8000).length() * 12.0, 0.0, 1.0)
	mood_time += sample_dt
	mood_energy = lerpf(mood_energy, energy, minf(sample_dt * 0.15, 1.0))
	mood_brightness = lerpf(mood_brightness, high, minf(sample_dt * 0.15, 1.0))
	if mood_time > 5.0:
		var target := fposmod(0.62 - mood_energy * 0.48 + mood_brightness * 0.22, 1.0)
		mood_hue = fposmod(mood_hue + wrapf(target - mood_hue, -0.5, 0.5) * minf(sample_dt * 0.08, 1.0), 1.0)
	baseline = lerpf(baseline, bass, minf(sample_dt * 2.0, 1.0))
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
	if not reactive or confidence < 3 or next_beat < clock:
		return base
	var target := next_beat
	while target < clock + base - 0.08:
		target += interval
	return clampf(target - clock, base * 0.8, base * 1.3)

func save_playlist() -> void:
	var cfg := ConfigFile.new()
	cfg.set_value("music", "tracks", playlist)
	cfg.set_value("music", "index", track_index)
	if cfg.save(PLAYLIST_PATH) != OK:
		status.text += " · Плейлист не сохранён"

func restore_playlist() -> void:
	var cfg := ConfigFile.new()
	if cfg.load(PLAYLIST_PATH) != OK or not playlist.is_empty():
		return
	var saved: Variant = cfg.get_value("music", "tracks", PackedStringArray())
	if saved is PackedStringArray and not saved.is_empty():
		playlist = saved
		var index: Variant = cfg.get_value("music", "index", 0)
		play_from(clampi(int(index) if index is int else 0, 0, playlist.size() - 1))

extends GutTest

const Rhythm = preload("res://music/rhythm_player.gd")

func test_inactive_music_keeps_original_timing() -> void:
	var rhythm = Rhythm.new()
	assert_almost_eq(rhythm.timing_delay(0.5), 0.5, 0.001)
	rhythm.free()

func test_beat_prediction_stays_bounded() -> void:
	var rhythm = Rhythm.new()
	rhythm.active = true
	rhythm.confidence = 5
	rhythm.clock = 10.0
	rhythm.next_beat = 10.5
	rhythm.interval = 0.5
	var delay: float = rhythm.timing_delay(0.6)
	assert_true(delay >= 0.48 and delay <= 0.78)
	rhythm.free()

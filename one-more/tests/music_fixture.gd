extends RefCounted

static func make_track(title: String) -> String:
	var stream := AudioStreamWAV.new()
	stream.format = AudioStreamWAV.FORMAT_16_BITS
	stream.mix_rate = 16000
	var samples := PackedByteArray()
	samples.resize(stream.mix_rate * 12)
	for sample in stream.mix_rate * 6:
		var t := float(sample) / stream.mix_rate
		var beat := fposmod(t, 0.5)
		var bass := sin(TAU * 67.0 * t) * exp(-beat * 18.0)
		var keys := sin(TAU * 330.0 * t) * 0.12 + sin(TAU * 495.0 * t) * 0.07
		var hat := sin(TAU * 3180.0 * t) * exp(-fposmod(t, 0.25) * 42.0) * 0.13
		samples.encode_s16(sample * 2, int((bass * 0.59 + keys + hat) * 30000.0))
	stream.data = samples
	var path := "user://" + title + ".wav"
	return path if stream.save_to_wav(path) == OK else ""

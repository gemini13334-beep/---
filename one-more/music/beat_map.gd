class_name OneMoreBeatMap
extends RefCounted

# Input: decoded mono PCM samples, normalized to -1..1.
# Run on a worker thread for long tracks.
static func analyze(samples: PackedFloat32Array, sample_rate: int) -> Dictionary:
	if sample_rate <= 0 or samples.is_empty():
		return {"beats": [], "bpm": 0.0}
	var hop := maxi(1, int(sample_rate * 0.01))
	var envelope := PackedFloat32Array()
	var low := 0.0
	var alpha := 1.0 - exp(-TAU * 150.0 / sample_rate)
	for start in range(0, samples.size(), hop):
		var energy := 0.0
		var end := mini(start + hop, samples.size())
		for i in range(start, end):
			low += alpha * (samples[i] - low)
			energy += low * low
		envelope.append(sqrt(energy / (end - start)))
	var beats: Array[float] = []
	var baseline := 0.0
	var last := -1.0
	for i in range(1, envelope.size() - 1):
		var value := envelope[i]
		baseline = lerpf(baseline, value, 0.025)
		var time := float(i * hop) / sample_rate
		if value > maxf(baseline * 1.5, 0.008) and value > envelope[i - 1] and value >= envelope[i + 1] and time - last >= 0.22:
			beats.append(time)
			last = time
	var intervals: Array[float] = []
	for i in range(1, beats.size()):
		var gap := beats[i] - beats[i - 1]
		if gap >= 0.25 and gap <= 1.0:
			intervals.append(gap)
	intervals.sort()
	var bpm := 0.0
	if not intervals.is_empty():
		bpm = 60.0 / intervals[intervals.size() / 2]
	return {"beats": beats, "bpm": bpm}

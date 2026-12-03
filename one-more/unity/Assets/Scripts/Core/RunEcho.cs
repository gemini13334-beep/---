using System;
using System.Collections.Generic;
using System.Numerics;

namespace OneMore.Core
{
    [Serializable]
    public sealed class RunEchoSnapshot
    {
        public int earned, used;
        public float sampleClock, remaining;
        public float[] recentX, recentZ, replayX, replayZ, recentT, replayT;
    }

    public sealed class RunEcho
    {
        public const int KillsRequired = 8;
        public const int UsesPerRun = 2;
        public const float ReplaySeconds = 3f;
        private const float LegacySampleInterval = .15f;
        private const int MaxPoints = 2048;
        private readonly List<(Vector2 point, float time)> recent = new List<(Vector2, float)>();
        private readonly List<(Vector2 point, float time)> replay = new List<(Vector2, float)>();
        private float clock;
        public float Remaining { get; private set; }
        public int Earned { get; private set; }
        public int Used { get; private set; }
        public bool IsActive => Remaining > 0 && replay.Count >= 2;
        public bool IsCharged => Earned >= KillsRequired && Used < UsesPerRun;
        public Vector2 Position
        {
            get
            {
                if (!IsActive) return Vector2.Zero;
                float t = Math.Clamp(Remaining, 0, ReplaySeconds);
                int first = 0, last = replay.Count - 1;
                while (last - first > 1)
                {
                    int middle = (first + last) / 2;
                    if (replay[middle].time <= t) first = middle;
                    else last = middle;
                }
                var a = replay[first];
                var b = replay[last];
                return Vector2.Lerp(a.point, b.point, Math.Clamp((t - a.time) / (b.time - a.time), 0, 1));
            }
        }

        public void Step(float dt, Vector2 position, List<(Vector2 point, float fraction)> corners = null)
        {
            Remaining = Math.Max(0, Remaining - dt);
            if (Remaining <= 0 && replay.Count != 0) replay.Clear();
            if (corners != null)
                foreach (var corner in corners) Record(corner.point, clock + dt * corner.fraction);
            clock += dt;
            Record(position, clock);
            float cutoff = clock - ReplaySeconds;
            int remove = Math.Max(0, recent.Count - MaxPoints);
            while (remove + 1 < recent.Count && recent[remove + 1].time <= cutoff) remove++;
            if (remove > 0) recent.RemoveRange(0, remove);
            if (recent.Count > 1 && recent[0].time < cutoff)
            {
                var a = recent[0];
                var b = recent[1];
                recent[0] = (Vector2.Lerp(a.point, b.point, (cutoff - a.time) / (b.time - a.time)), cutoff);
            }
        }

        private void Record(Vector2 point, float time)
        {
            if (recent.Count > 0 && recent[recent.Count - 1].time == time)
                recent[recent.Count - 1] = (point, time);
            else
                recent.Add((point, time));
        }

        public void AddKill()
        {
            if (Used < UsesPerRun) Earned = Math.Min(KillsRequired, Earned + 1);
        }

        public bool CanTrigger(Vector2 position)
        {
            if (!IsCharged || IsActive || recent.Count < 2 || clock - recent[0].time < .6f) return false;
            // Circling back near the start also counts, but standing on one spot does not.
            float movement = Vector2.Distance(recent[recent.Count-1].point,position);
            for (int i = 1; i < recent.Count; i++)
            {
                movement += Vector2.Distance(recent[i-1].point,recent[i].point);
                if (movement >= 1.6f) return true;
            }
            return false;
        }

        public bool Trigger(Vector2 position)
        {
            if (!CanTrigger(position)) return false;
            replay.Clear();
            foreach (var point in recent)
            {
                float time = Math.Clamp(ReplaySeconds - (clock - point.time), 0, ReplaySeconds);
                if (replay.Count == 0 || time > replay[replay.Count - 1].time)
                    replay.Add((point.point, time));
            }
            replay[replay.Count - 1] = (position, ReplaySeconds);
            Earned = 0;
            Used++;
            Remaining = ReplaySeconds;
            return true;
        }

        public bool Distracts(Vector2 enemy, Vector2 player, ArenaLayout arena)
        {
            if (!IsActive) return false;
            Vector2 decoy = Position;
            float toPlayer = Vector2.DistanceSquared(enemy,player), toEcho = Vector2.DistanceSquared(enemy,decoy);
            return toPlayer > 2.25f && toEcho < 64f && toEcho + 2.0f < toPlayer &&
                (arena == null || !arena.Blocks(enemy,decoy));
        }

        private static float[] Axis(List<(Vector2 point, float time)> source,int axis)
        {
            var output = new float[source.Count];
            for (int i=0;i<output.Length;i++)
                output[i] = axis == 0 ? source[i].point.X : axis == 1 ? source[i].point.Y : source[i].time;
            return output;
        }

        public RunEchoSnapshot Capture() => new RunEchoSnapshot
        {
            earned = Earned, used = Used, remaining = Remaining,
            recentX = Axis(recent,0), recentZ = Axis(recent,1), recentT = Axis(recent,2),
            replayX = Axis(replay,0), replayZ = Axis(replay,1), replayT = Axis(replay,2)
        };

        private static bool ValidPath(float[] xs,float[] zs,float[] times,float bound,bool active)
        {
            if (xs == null || zs == null || xs.Length != zs.Length || xs.Length > MaxPoints) return false;
            bool legacy = times == null || times.Length == 0;
            if (legacy && xs.Length > 22 || !legacy && times.Length != xs.Length) return false;
            for (int i=0;i<xs.Length;i++)
                if (!float.IsFinite(xs[i]) || !float.IsFinite(zs[i]) || Math.Abs(xs[i]) > bound || Math.Abs(zs[i]) > bound ||
                    !legacy && (!float.IsFinite(times[i]) || times[i] < 0 || i > 0 && times[i] <= times[i - 1]))
                    return false;
            return legacy || times[times.Length - 1] - times[0] <= ReplaySeconds + .001f &&
                (!active || times[times.Length - 1] == ReplaySeconds);
        }

        private static void LoadPath(List<(Vector2 point, float time)> path, float[] xs, float[] zs, float[] times, float legacyStep)
        {
            bool legacy = times == null || times.Length == 0;
            path.Clear();
            for (int i = 0; i < xs.Length; i++)
                path.Add((new Vector2(xs[i], zs[i]), legacy ? i * legacyStep : times[i]));
        }

        public bool TryLoad(RunEchoSnapshot state,float bound,int kills)
        {
            if (state == null) return true; // legacy checkpoint, before Echo was added
            if (state.earned < 0 || state.earned > KillsRequired || state.used < 0 || state.used > UsesPerRun ||
                state.used * KillsRequired + state.earned > kills ||
                !float.IsFinite(state.sampleClock) || state.sampleClock < 0 || state.sampleClock > LegacySampleInterval ||
                !float.IsFinite(state.remaining) || state.remaining < 0 || state.remaining > ReplaySeconds ||
                !ValidPath(state.recentX,state.recentZ,state.recentT,bound,false) ||
                !ValidPath(state.replayX,state.replayZ,state.replayT,bound,true) ||
                (state.remaining > 0 && (state.used == 0 || state.replayX.Length < 2)) ||
                (state.remaining == 0 && state.replayX.Length != 0))
                return false;
            Earned = state.earned; Used = state.used; Remaining = state.remaining;
            LoadPath(recent, state.recentX, state.recentZ, state.recentT, LegacySampleInterval);
            LoadPath(replay, state.replayX, state.replayZ, state.replayT, ReplaySeconds / Math.Max(1,state.replayX.Length - 1));
            if (replay.Count > 0) replay[replay.Count - 1] = (replay[replay.Count - 1].point, ReplaySeconds);
            clock = recent.Count > 0 ? recent[recent.Count - 1].time : 0;
            return true;
        }
    }
}

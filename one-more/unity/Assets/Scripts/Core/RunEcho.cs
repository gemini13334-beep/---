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
        public float[] recentX, recentZ, replayX, replayZ;
    }

    public sealed class RunEcho
    {
        public const int KillsRequired = 8;
        public const int UsesPerRun = 2;
        public const float ReplaySeconds = 3f;
        private const float SampleInterval = .15f;
        private const int Samples = 21;
        private readonly List<Vector2> recent = new List<Vector2>(Samples);
        private readonly List<Vector2> replay = new List<Vector2>(Samples + 1);
        private float sampleClock = SampleInterval;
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
                float t = Math.Clamp(Remaining / ReplaySeconds,0,1) * (replay.Count - 1);
                int i = Math.Min(replay.Count - 2,(int)t);
                return Vector2.Lerp(replay[i],replay[i+1],t-i);
            }
        }

        public void Step(float dt,Vector2 position)
        {
            Remaining = Math.Max(0, Remaining - dt);
            if (Remaining <= 0 && replay.Count != 0) replay.Clear();
            sampleClock += dt;
            if (sampleClock < SampleInterval) return;
            sampleClock %= SampleInterval;
            if (recent.Count == Samples) recent.RemoveAt(0);
            recent.Add(position);
        }

        public void AddKill()
        {
            if (Used < UsesPerRun) Earned = Math.Min(KillsRequired, Earned + 1);
        }

        public bool CanTrigger(Vector2 position)
        {
            if (!IsCharged || IsActive || recent.Count < 6) return false;
            // Circling back near the start also counts, but standing on one spot does not.
            float movement = Vector2.Distance(recent[recent.Count-1],position);
            for (int i = 1; i < recent.Count; i++)
            {
                movement += Vector2.Distance(recent[i-1],recent[i]);
                if (movement >= 1.6f) return true;
            }
            return false;
        }

        public bool Trigger(Vector2 position)
        {
            if (!CanTrigger(position)) return false;
            replay.Clear();
            replay.AddRange(recent);
            if (Vector2.DistanceSquared(replay[replay.Count-1],position) >= .0001f) replay.Add(position);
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

        private static float[] Axis(List<Vector2> source,bool x)
        {
            var output = new float[source.Count];
            for (int i=0;i<output.Length;i++) output[i] = x ? source[i].X : source[i].Y;
            return output;
        }

        public RunEchoSnapshot Capture() => new RunEchoSnapshot
        {
            earned = Earned, used = Used, sampleClock = sampleClock, remaining = Remaining,
            recentX = Axis(recent,true), recentZ = Axis(recent,false),
            replayX = Axis(replay,true), replayZ = Axis(replay,false)
        };

        private static bool ValidPath(float[] xs,float[] zs,int capacity,float bound)
        {
            if (xs == null || zs == null || xs.Length != zs.Length || xs.Length > capacity) return false;
            for (int i=0;i<xs.Length;i++)
                if (!float.IsFinite(xs[i]) || !float.IsFinite(zs[i]) || Math.Abs(xs[i]) > bound || Math.Abs(zs[i]) > bound)
                    return false;
            return true;
        }

        public bool TryLoad(RunEchoSnapshot state,float bound,int kills)
        {
            if (state == null) return true; // legacy checkpoint, before Echo was added
            if (state.earned < 0 || state.earned > KillsRequired || state.used < 0 || state.used > UsesPerRun ||
                state.used * KillsRequired + state.earned > kills ||
                !float.IsFinite(state.sampleClock) || state.sampleClock < 0 || state.sampleClock > SampleInterval ||
                !float.IsFinite(state.remaining) || state.remaining < 0 || state.remaining > ReplaySeconds ||
                !ValidPath(state.recentX,state.recentZ,Samples,bound) ||
                !ValidPath(state.replayX,state.replayZ,Samples+1,bound) ||
                (state.remaining > 0 && (state.used == 0 || state.replayX.Length < 2)) ||
                (state.remaining == 0 && state.replayX.Length != 0))
                return false;
            Earned = state.earned; Used = state.used; sampleClock = state.sampleClock; Remaining = state.remaining;
            recent.Clear(); replay.Clear();
            for (int i=0;i<state.recentX.Length;i++) recent.Add(new Vector2(state.recentX[i],state.recentZ[i]));
            for (int i=0;i<state.replayX.Length;i++) replay.Add(new Vector2(state.replayX[i],state.replayZ[i]));
            return true;
        }
    }
}

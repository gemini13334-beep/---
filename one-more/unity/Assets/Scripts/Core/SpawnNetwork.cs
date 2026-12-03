using System;
using System.Numerics;

namespace OneMore.Core
{
    // JSON roles: 0 lane, 1 flank, 2 supply. Coordinates are fixed per arena.
    [Serializable]
    public sealed class ArenaSpawn
    {
        public float x, z;
        public int role;
        public Vector2 Point => new Vector2(x,z);
    }

    public static class SpawnNetwork
    {
        public static int PreferredRole(RunFocus focus) =>
            focus == RunFocus.Assault ? 0 : focus == RunFocus.Endurance ? 1 : focus == RunFocus.Scavenge ? 2 : -1;

        public static ArenaSpawn Pick(ArenaLayout layout, Vector2 player, Vector2 heading,
            RunFocus focus, ArenaSpawn previous, Random random)
        {
            if (layout?.spawns == null) return null;
            heading = heading.LengthSquared() > .001f ? Vector2.Normalize(heading) : Vector2.UnitY;
            int desired = PreferredRole(focus);
            ArenaSpawn best = null;
            float bestScore = float.NegativeInfinity;
            foreach (ArenaSpawn candidate in layout.spawns)
            {
                Vector2 delta = candidate.Point - player;
                float d2 = delta.LengthSquared();
                if (d2 < 81f || d2 > 900f) continue;
                float d = MathF.Sqrt(d2);
                float front = Vector2.Dot(heading, delta / d);
                float direction = focus == RunFocus.Assault ? front * 3.25f :
                    focus == RunFocus.Endurance ? (1f - Math.Abs(front)) * 3.25f :
                    focus == RunFocus.Scavenge ? -front * 1.8f : 0;
                float score = -Math.Abs(d - 14f) * .42f + direction +
                    (candidate.role == desired ? 6.5f : 0) - (candidate == previous ? 3.5f : 0) +
                    (float)random.NextDouble() * .85f;
                if (score > bestScore) { bestScore = score; best = candidate; }
            }
            return best;
        }
    }
}

using System;
using System.Numerics;

namespace OneMore.Core
{
    [Serializable]
    public sealed class ArenaObstacle
    {
        public string kit;
        public float x, z, width, depth, height;
        public Vector2 Min(float radius) => new Vector2(x - width * .5f - radius, z - depth * .5f - radius);
        public Vector2 Max(float radius) => new Vector2(x + width * .5f + radius, z + depth * .5f + radius);
        public bool Contains(Vector2 p, float radius)
        {
            Vector2 min = Min(radius), max = Max(radius);
            return p.X > min.X && p.X < max.X && p.Y > min.Y && p.Y < max.Y;
        }
    }

    [Serializable]
    public sealed class ArenaLayout
    {
        public int biome;
        public ArenaObstacle[] obstacles;

        private static bool SafeKitName(string value)
        {
            if (string.IsNullOrEmpty(value) || value.Length > 24) return false;
            foreach (char c in value)
                if ((c < 'a' || c > 'z') && (c < '0' || c > '9') && c != '_') return false;
            return true;
        }

        public float SurfaceHeight(float x, float z, float limit)
        {
            double height = TerrainHeight.Sample(biome, x, z, limit);
            double influence = 1d;
            foreach (var o in obstacles)
            {
                float dx = Math.Max(0, Math.Abs(x - o.x) - o.width * .5f);
                float dz = Math.Max(0, Math.Abs(z - o.z) - o.depth * .5f);
                float q = Math.Max(dx, dz) / 1.55f;
                if (q >= 1f) continue;
                float baseY = TerrainHeight.Sample(biome, o.x, o.z, limit);
                if (q < .0001f) return baseY;
                double ratio = (1d - q) / q;
                double weight = ratio * ratio;
                height += baseY * weight;
                influence += weight;
            }
            return (float)(height / influence);
        }

        public bool IsValid(int expectedBiome, float limit)
        {
            if (biome != expectedBiome || obstacles == null || obstacles.Length == 0 || obstacles.Length > 96)
                return false;
            for (int i = 0; i < obstacles.Length; i++)
            {
                var o = obstacles[i];
                if (o == null || !SafeKitName(o.kit) ||
                    !float.IsFinite(o.x) || !float.IsFinite(o.z) || !float.IsFinite(o.height) ||
                    !(o.width >= .5f && o.width <= 16f && o.depth >= .5f && o.depth <= 16f &&
                      o.height >= .5f && o.height <= 8f) ||
                    Math.Abs(o.x) + o.width * .5f > limit - 2f || Math.Abs(o.z) + o.depth * .5f > limit - 2f ||
                    o.Contains(Vector2.Zero, 2f))
                    return false;
                for (int j = 0; j < i; j++)
                {
                    Vector2 a = o.Min(.45f), b = o.Max(.45f), c = obstacles[j].Min(.45f), d = obstacles[j].Max(.45f);
                    if (a.X < d.X && c.X < b.X && a.Y < d.Y && c.Y < b.Y) return false;
                }
            }
            return true;
        }

        public bool IsFree(Vector2 point, float radius)
        {
            foreach (var o in obstacles)
                if (o.Contains(point, radius)) return false;
            return true;
        }

        public Vector2 FindFree(Vector2 point, float radius, float limit)
        {
            if (IsFree(point, radius)) return point;
            for (int r = 1; r <= 24; r++)
                for (int n = 0; n < 8; n++)
                {
                    double a = n * Math.PI / 4;
                    var p = point + new Vector2((float)Math.Cos(a), (float)Math.Sin(a)) * (.5f * r);
                    if (Math.Abs(p.X) <= limit && Math.Abs(p.Y) <= limit && IsFree(p, radius)) return p;
                }
            return Vector2.Zero; // The validated layout always leaves ample space at the origin.
        }

        public bool Blocks(Vector2 from, Vector2 to, float radius = 0f) =>
            Hit(from, to - from, radius, out _, out _) != null;

        public Vector2 Move(Vector2 from, Vector2 displacement, float radius)
        {
            // Swept radius-expanded boxes, so even fast movement cannot tunnel through thin barriers.
            for (int contact = 0; contact < 3 && displacement.LengthSquared() > 1e-10f; contact++)
            {
                if (Hit(from, displacement, radius, out float fraction, out Vector2 normal) == null)
                    return from + displacement;
                float before = Math.Max(0, fraction - .003f / displacement.Length());
                from += displacement * before;
                displacement *= 1f - fraction;
                float inward = Vector2.Dot(displacement, normal);
                if (inward < 0) displacement -= normal * inward;
            }
            return from;
        }

        public Vector2 Steer(Vector2 from, Vector2 target, float distance, float radius)
        {
            Vector2 route = target - from;
            if (route.LengthSquared() <= 1e-9f) return from;
            var blocker = Hit(from, route, radius, out _, out _);
            if (blocker != null)
            {
                Vector2 lo = blocker.Min(radius + .16f), hi = blocker.Max(radius + .16f);
                float best = float.MaxValue;
                Vector2 waypoint = from;
                Vector2 Corner(int i) => new Vector2((i & 1) == 0 ? lo.X : hi.X, (i & 2) == 0 ? lo.Y : hi.Y);
                bool ClearsFirst(Vector2 p) => Hit(p, target - p, radius, out _, out _) != blocker;
                for (int i = 0; i < 4; i++)
                {
                    Vector2 p = Corner(i);
                    if (Vector2.DistanceSquared(p, from) < .0025f || Blocks(from, p, radius))
                        continue;
                    float rest = Vector2.Distance(p, target);
                    if (!ClearsFirst(p))
                    {
                        rest = float.MaxValue;
                        for (int j = 0; j < 4; j++)
                        {
                            if (j == i) continue;
                            Vector2 q = Corner(j);
                            if (ClearsFirst(q) && !Blocks(p, q, radius))
                                rest = Math.Min(rest, Vector2.Distance(p, q) + Vector2.Distance(q, target));
                        }
                    }
                    float score = Vector2.Distance(from, p) + rest;
                    if (score < best) { best = score; waypoint = p; }
                }
                if (best < float.MaxValue) route = waypoint - from;
            }
            return Move(from, Vector2.Normalize(route) * Math.Min(route.Length(), distance), radius);
        }

        private ArenaObstacle Hit(Vector2 from, Vector2 delta, float radius, out float hitAt, out Vector2 normal)
        {
            ArenaObstacle hit = null;
            hitAt = 1f;
            normal = Vector2.Zero;
            if (delta.LengthSquared() < 1e-12f) return null;
            foreach (var o in obstacles)
            {
                Vector2 lo = o.Min(radius), hi = o.Max(radius);
                float near = 0f, far = 1f;
                Vector2 axis = Vector2.Zero;
                if (Slab(from.X, delta.X, lo.X, hi.X, Vector2.UnitX, ref near, ref far, ref axis) &&
                    Slab(from.Y, delta.Y, lo.Y, hi.Y, Vector2.UnitY, ref near, ref far, ref axis) &&
                    near < hitAt && axis != Vector2.Zero)
                {
                    hit = o; hitAt = near; normal = axis;
                }
            }
            return hit;
        }

        private static bool Slab(float p, float d, float lo, float hi, Vector2 axis,
            ref float near, ref float far, ref Vector2 normal)
        {
            if (Math.Abs(d) < 1e-7f) return p > lo && p < hi;
            float a = (lo - p) / d, b = (hi - p) / d;
            if (a > b) { (a, b) = (b, a); } else axis = -axis;
            if (a >= near)
            {
                near = a;
                normal = axis;
            }
            far = Math.Min(far, b);
            return near < far && far > 0;
        }
    }
}

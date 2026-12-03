using System;
using System.Numerics;

namespace OneMore.Core
{
    public enum BossAttackShape { Pulse, Corridor, TargetedPulse, Ring, Cross }

    public readonly struct BossProfile
    {
        public readonly string Name;
        public readonly ActorKind Kind;
        public readonly BossAttackShape Shape;
        public readonly float Windup, Cooldown, MoveSpeed, Damage, TriggerRadius;
        internal readonly float Reach, HalfWidth, Inner, Outer;
        private readonly int baseHealth;

        internal BossProfile(string name, ActorKind kind, BossAttackShape shape, int baseHealth,
            float moveSpeed, float windup, float cooldown, float damage, float triggerRadius,
            float reach = 0, float halfWidth = 0, float inner = 0, float outer = 0)
        {
            Name = name; Kind = kind; Shape = shape; this.baseHealth = baseHealth;
            MoveSpeed = moveSpeed; Windup = windup; Cooldown = cooldown; Damage = damage;
            TriggerRadius = triggerRadius;
            Reach = reach; HalfWidth = halfWidth; Inner = inner; Outer = outer;
        }

        public int Health(int stage, int gateRank = -1) =>
            baseHealth + Math.Clamp(stage, 0, 100) * 4 + Math.Clamp(gateRank, 0, 6) * 12;
    }

    // Primitive fields so Unity's JsonUtility can persist an attack midway through its windup.
    [Serializable]
    public struct BossTelegraph
    {
        public BossAttackShape shape;
        public float centerX, centerZ, headingX, headingZ, reach, halfWidth, inner, outer;
        public Vector2 Center => new Vector2(centerX, centerZ);
        public Vector2 Heading => new Vector2(headingX, headingZ);
        private Vector2 Right => new Vector2(headingZ, -headingX);
        public int OutlineCount => shape == BossAttackShape.Ring ? 2 : 1;

        public bool IsValid()
        {
            if (shape < BossAttackShape.Pulse || shape > BossAttackShape.Cross ||
                !float.IsFinite(centerX) || !float.IsFinite(centerZ) ||
                !float.IsFinite(headingX) || !float.IsFinite(headingZ) ||
                !float.IsFinite(reach) || !float.IsFinite(halfWidth) || !float.IsFinite(inner) ||
                !float.IsFinite(outer) || Math.Abs(Heading.LengthSquared() - 1f) > .002f ||
                reach < 0f || halfWidth < 0f || inner < 0f || outer < 0f)
                return false;
            switch (shape)
            {
                case BossAttackShape.Pulse:
                case BossAttackShape.TargetedPulse: return outer > 0f && outer <= 20f && inner == 0f;
                case BossAttackShape.Ring: return outer <= 20f && inner > 0f && outer > inner;
                case BossAttackShape.Corridor:
                case BossAttackShape.Cross: return reach > halfWidth && reach <= 20f && halfWidth > 0f;
                default: return false;
            }
        }

        public bool Contains(Vector2 position)
        {
            if (!float.IsFinite(position.X) || !float.IsFinite(position.Y)) return false;
            var delta = position - Center;
            float d2 = delta.LengthSquared();
            switch (shape)
            {
                case BossAttackShape.Pulse:
                case BossAttackShape.TargetedPulse: return d2 <= outer * outer;
                case BossAttackShape.Ring: return d2 >= inner * inner && d2 <= outer * outer;
                case BossAttackShape.Corridor:
                    float forward = Vector2.Dot(delta, Heading);
                    return forward >= 0 && forward <= reach &&
                        Math.Abs(Vector2.Dot(delta, Right)) <= halfWidth;
                case BossAttackShape.Cross:
                    float x = Math.Abs(Vector2.Dot(delta, Right)), z = Math.Abs(Vector2.Dot(delta, Heading));
                    return (x <= halfWidth && z <= reach) || (x <= reach && z <= halfWidth);
                default: return false;
            }
        }

        public int PointCount(int loop)
        {
            if (loop < 0 || loop >= OutlineCount) return 0;
            return shape == BossAttackShape.Corridor ? 4 : shape == BossAttackShape.Cross ? 12 : 32;
        }

        // Points are unique; renderers can close each loop separately.
        public Vector2 Point(int loop, int i)
        {
            int count = PointCount(loop);
            if (i < 0 || i >= count) throw new ArgumentOutOfRangeException(nameof(i));
            if (shape == BossAttackShape.Corridor)
            {
                float x = i == 0 || i == 3 ? -halfWidth : halfWidth;
                float z = i >= 2 ? reach : 0;
                return Center + Right * x + Heading * z;
            }
            if (shape == BossAttackShape.Cross)
            {
                float a = halfWidth, r = reach;
                Vector2 local;
                switch (i)
                {
                    case 0: local = new Vector2(-a, -r); break;
                    case 1: local = new Vector2(a, -r); break;
                    case 2: local = new Vector2(a, -a); break;
                    case 3: local = new Vector2(r, -a); break;
                    case 4: local = new Vector2(r, a); break;
                    case 5: local = new Vector2(a, a); break;
                    case 6: local = new Vector2(a, r); break;
                    case 7: local = new Vector2(-a, r); break;
                    case 8: local = new Vector2(-a, a); break;
                    case 9: local = new Vector2(-r, a); break;
                    case 10: local = new Vector2(-r, -a); break;
                    default: local = new Vector2(-a, -a); break;
                }
                return Center + Right * local.X + Heading * local.Y;
            }
            float radius = loop == 0 ? outer : inner;
            float angle = i * (2f * MathF.PI / count);
            return Center + new Vector2(MathF.Cos(angle), MathF.Sin(angle)) * radius;
        }
    }

    public static class BossRules
    {
        private static readonly BossProfile[] Profiles =
        {
            new BossProfile("Лесной страж", ActorKind.Overlord, BossAttackShape.Pulse, 24,
                1.5f, .90f, 4f, 24f, 3.45f, outer: 3.6f),
            new BossProfile("Начальник депо", ActorKind.Overlord, BossAttackShape.Corridor, 26,
                1.6f, 1.05f, 4.3f, 27f, 7.1f, reach: 7.5f, halfWidth: 1.25f),
            new BossProfile("Песчаный охотник", ActorKind.Overlord, BossAttackShape.TargetedPulse, 25,
                1.75f, 1.0f, 3.8f, 22f, 9f, outer: 2.35f),
            new BossProfile("Полярный страж", ActorKind.Crystal, BossAttackShape.Ring, 30,
                1.4f, 1.2f, 4.6f, 28f, 5.55f, inner: 2.15f, outer: 5.65f),
            new BossProfile("Сердце вулкана", ActorKind.Inferno, BossAttackShape.Cross, 36,
                1.45f, 1.3f, 4.75f, 31f, 6.15f, reach: 6.25f, halfWidth: 1.1f)
        };

        public static BossProfile ForBiome(int biome) =>
            Profiles[biome >= 0 && biome < Profiles.Length ? biome : 0];

        public static BossTelegraph Telegraph(BossProfile profile, Vector2 bossPosition, Vector2 playerPosition)
        {
            Vector2 delta = playerPosition - bossPosition;
            Vector2 aim = delta.LengthSquared() > .0001f ? Vector2.Normalize(delta) : Vector2.UnitY;
            Vector2 anchor = profile.Shape == BossAttackShape.TargetedPulse ? playerPosition : bossPosition;
            return new BossTelegraph
            {
                shape = profile.Shape, centerX = anchor.X, centerZ = anchor.Y,
                headingX = aim.X, headingZ = aim.Y, reach = profile.Reach,
                halfWidth = profile.HalfWidth, inner = profile.Inner, outer = profile.Outer
            };
        }
    }
}

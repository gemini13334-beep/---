using System;

namespace OneMore.Core
{
    public static class TerrainHeight
    {
        public static float Sample(int biome, float x, float z, float playableHalf = 72f)
        {
            double soft = Math.Sin(x * .14 + z * .066) * Math.Sin(z * .15 - x * .047);
            double ridges = Math.Sin(z * .081 + x * .13) * Math.Cos(x * .057 - z * .08);
            double outskirts = Smooth(playableHalf + 3, playableHalf + 29, Math.Max(Math.Abs(x), Math.Abs(z)));
            double feature;
            switch (biome)
            {
                case 0:
                    double trail = Math.Sin(z * .107) * 5.4 - z * .20;
                    feature = (soft * .51 + ridges * .24) * (.40 + .60 * Smooth(2.4, 11, Math.Abs(x - trail)));
                    break;
                case 1:
                    double roadside = Math.Min(Math.Abs(x + z * .18), Math.Abs(z - 34));
                    feature = soft * .56 * Smooth(2.2, 8.5, roadside) + ridges * .14;
                    break;
                case 2:
                    feature = soft * .56 + ridges * .59 + Math.Sin(z * .094 + Math.Sin(x * .061) * 1.33) * 1.25;
                    break;
                case 3:
                    double ridge = Math.Abs(x - Math.Sin(z * .061) * 12 - z * .17 + 11);
                    feature = soft * .67 + ridges * .52 + Smooth(3.5, 14.5, ridge) * 1.25 - 1.25;
                    break;
                case 4:
                    double fissure = Math.Abs(x - Math.Cos(z * .078) * 9 + z * .29 - 10);
                    feature = soft * .87 + ridges * .62 + Smooth(1.5, 10, fissure) * 1.3 - 1.3;
                    break;
                default:
                    throw new ArgumentOutOfRangeException(nameof(biome));
            }
            return (float)(feature + outskirts * (4.3 + 2.0 * ridges));
        }

        private static double Smooth(double a, double b, double x)
        {
            double t = Math.Clamp((x - a) / (b - a), 0.0, 1.0);
            return t * t * (3 - 2 * t);
        }
    }
}

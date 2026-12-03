using System;

namespace OneMore.Core
{
    // Independent of the renderer so clock and scroll behavior are covered by port checks.
    public static class InterfaceRules
    {
        public const int SprintSeconds = 60;
        public const int GateSeconds = 120;

        public static int ClockSeconds(RunMode mode, float elapsed)
        {
            elapsed = float.IsNaN(elapsed) || float.IsInfinity(elapsed) ? 0 : Math.Max(0, elapsed);
            if (mode == RunMode.Endless) return (int)Math.Min(int.MaxValue, Math.Floor(elapsed));
            int duration = mode == RunMode.Gate ? GateSeconds : SprintSeconds;
            return (int)Math.Ceiling(Math.Max(0, duration - elapsed));
        }

        public static float ScrollHeight(float viewport, float content) =>
            Math.Max(1f, Math.Max(viewport, content));

        public static bool TimerWarning(RunMode mode, int displaySeconds) =>
            mode != RunMode.Endless && displaySeconds <= 10;
    }
}

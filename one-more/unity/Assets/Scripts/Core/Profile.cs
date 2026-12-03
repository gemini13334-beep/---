using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;

namespace OneMore.Core
{
    public sealed class Profile
    {
        private static readonly int[] QuestBases = { 20, 3, 5000 };
        private readonly Dictionary<string, Dictionary<string, string>> sections;
        public long Best { get; set; }
        public long SprintBest { get; set; }
        public long Credits { get; set; }
        public long Runs { get; set; }
        public long Kills { get; set; }
        public int HunterLevel { get; set; }
        public int HunterXp { get; set; }
        public int Points { get; set; }
        public int Selected { get; set; }
        public HashSet<int> Owned { get; }
        public int[] Stats { get; }
        public long[] QuestProgress { get; }
        public long[] QuestTiers { get; }
        public long[] GateWins { get; }

        private Profile(Dictionary<string, Dictionary<string, string>> input, Catalog catalog, bool fresh)
        {
            sections = input;
            Best = Number("records", "best");
            SprintBest = Number("records", "sprint");
            Credits = Number("records", "credits");
            Runs = Number("records", "runs");
            Kills = Number("records", "kills");
            HunterLevel = (int)Math.Clamp(Number("awakening", "level", 1), 1, 1000);
            HunterXp = (int)Math.Min(Number("awakening", "xp"), HunterLevel * 100 - 1);
            Points = (int)Math.Min(Number("awakening", "points"), 3000);
            Stats = Vector("awakening", "stats", 5, 3000).Select(value => (int)value).ToArray();
            QuestProgress = Vector("quests", "progress", 3, 1000000000);
            QuestTiers = Vector("quests", "tiers", 3, 1000);
            GateWins = Vector("gates", "wins", catalog.gateLevels.Length, long.MaxValue);
            Owned = new HashSet<int>(ParseArray(Get("collection", "owned"))
                .Where(id => id >= 0 && id < catalog.heroes.Length).Select(id => (int)id));
            Owned.Add(0);
            Owned.Add(catalog.defaultHero);
            long selection = Number("collection", "selected", fresh ? catalog.defaultHero : 0);
            Selected = selection < catalog.heroes.Length && Owned.Contains((int)selection) ? (int)selection : 0;
        }

        public static Profile New(Catalog catalog) => new Profile(new Dictionary<string, Dictionary<string, string>>(), catalog, true);

        public static bool TryRead(string path, Catalog catalog, out Profile profile)
        {
            profile = null;
            if (!File.Exists(path))
                return false;
            try
            {
                var sections = new Dictionary<string, Dictionary<string, string>>();
                Dictionary<string, string> current = null;
                foreach (string original in File.ReadLines(path))
                {
                    string line = original.Trim();
                    if (line.Length == 0 || line.StartsWith(";") || line.StartsWith("#"))
                        continue;
                    if (line.StartsWith("[") && line.EndsWith("]"))
                    {
                        string name = line.Substring(1, line.Length - 2);
                        current = new Dictionary<string, string>();
                        sections[name] = current;
                        continue;
                    }
                    int separator = line.IndexOf('=');
                    if (separator <= 0 || separator == line.Length - 1 || current == null)
                        return false;
                    current[line.Substring(0, separator).Trim()] = line.Substring(separator + 1).Trim();
                }
                if (!sections.TryGetValue("records", out var records) || !records.TryGetValue("best", out string best) || !long.TryParse(best, out _))
                    return false;
                profile = new Profile(sections, catalog, false);
                return true;
            }
            catch (IOException)
            {
                return false;
            }
            catch (UnauthorizedAccessException)
            {
                return false;
            }
        }

        public static Profile Load(string path, Catalog catalog)
        {
            if (TryRead(path, catalog, out Profile primary))
                return primary;
            return TryRead(BackupPath(path), catalog, out Profile backup) ? backup : New(catalog);
        }

        public bool TrySave(string path, Catalog catalog)
        {
            string temporary = path + ".tmp";
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path)));
                WriteFields();
                File.WriteAllLines(temporary, sections.SelectMany(section =>
                    new[] { "[" + section.Key + "]" }.Concat(section.Value.Select(entry => entry.Key + "=" + entry.Value)).Append("")));
                if (TryRead(path, catalog, out _))
                    File.Replace(temporary, path, BackupPath(path));
                else if (File.Exists(path))
                    File.Replace(temporary, path, null);
                else
                    File.Move(temporary, path);
                return true;
            }
            catch (IOException)
            {
                return false;
            }
            catch (UnauthorizedAccessException)
            {
                return false;
            }
        }

        public bool TrySpend(long cost, Func<bool> save)
        {
            if (cost < 0 || Credits < cost)
                return false;
            Credits -= cost;
            if (save())
                return true;
            Credits += cost;
            return false;
        }

        public void AddHunterExperience(int amount)
        {
            HunterXp += Math.Max(0, amount);
            while (HunterLevel < 1000 && HunterXp >= HunterLevel * 100)
            {
                HunterXp -= HunterLevel * 100;
                HunterLevel++;
                Points += 3;
            }
            HunterXp = Math.Min(HunterXp, HunterLevel * 100 - 1);
        }

        public long QuestTarget(int index) => QuestBases[index] * (QuestTiers[index] + 1);

        public bool TryClaimQuest(int index, Func<bool> save)
        {
            if (index < 0 || index >= QuestBases.Length || QuestTiers[index] >= 1000 || QuestProgress[index] < QuestTarget(index))
                return false;
            long target = QuestTarget(index);
            int previousLevel = HunterLevel;
            int previousXp = HunterXp;
            int previousPoints = Points;
            int tier = (int)++QuestTiers[index];
            QuestProgress[index] -= target;
            AddHunterExperience(100 * tier);
            Credits += 50 * tier;
            if (save()) return true;
            Credits -= 50 * tier;
            QuestTiers[index]--;
            QuestProgress[index] += target;
            HunterLevel = previousLevel;
            HunterXp = previousXp;
            Points = previousPoints;
            return false;
        }

        private void WriteFields()
        {
            Set("records", "best", Best);
            Set("records", "sprint", SprintBest);
            Set("records", "credits", Credits);
            Set("records", "runs", Runs);
            Set("records", "kills", Kills);
            Set("collection", "owned", Encode(Owned.OrderBy(id => id)));
            Set("collection", "selected", Selected);
            Set("awakening", "level", HunterLevel);
            Set("awakening", "xp", HunterXp);
            Set("awakening", "points", Points);
            Set("awakening", "stats", Encode(Stats));
            Set("quests", "progress", Encode(QuestProgress));
            Set("quests", "tiers", Encode(QuestTiers));
            Set("gates", "wins", Encode(GateWins));
            Set("meta", "version", 4);
        }

        private static string BackupPath(string path) => Path.Combine(Path.GetDirectoryName(path) ?? "", "records.backup.cfg");

        private static string Encode<T>(IEnumerable<T> values) => "Array[int]([" + string.Join(", ", values) + "])";

        private void Set(string section, string key, long value) => Set(section, key, value.ToString(CultureInfo.InvariantCulture));

        private void Set(string section, string key, string value)
        {
            if (!sections.TryGetValue(section, out var fields))
                sections.Add(section, fields = new Dictionary<string, string>());
            fields[key] = value;
        }

        private string Get(string section, string key)
        {
            return sections.TryGetValue(section, out var fields) && fields.TryGetValue(key, out string value) ? value : "";
        }

        private long Number(string section, string key, long fallback = 0)
        {
            return long.TryParse(Get(section, key), NumberStyles.Integer, CultureInfo.InvariantCulture, out long value)
                ? Math.Max(0, value) : fallback;
        }

        private long[] Vector(string section, string key, int length, long limit)
        {
            long[] values = ParseArray(Get(section, key));
            return values.Length == length ? values.Select(value => Math.Clamp(value, 0, limit)).ToArray() : new long[length];
        }

        private static long[] ParseArray(string value)
        {
            int begin = value.IndexOf('[');
            if (value.StartsWith("Array[int]("))
                begin = value.IndexOf('[', begin + 1);
            int end = value.LastIndexOf(']');
            if (begin < 0 || end <= begin + 1)
                return Array.Empty<long>();
            string[] entries = value.Substring(begin + 1, end - begin - 1).Split(',');
            var parsed = new long[entries.Length];
            for (int i = 0; i < entries.Length; i++)
                if (!long.TryParse(entries[i], NumberStyles.Integer, CultureInfo.InvariantCulture, out parsed[i]))
                    return Array.Empty<long>();
            return parsed;
        }
    }
}

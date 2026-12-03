using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text;

namespace OneMore.Core
{
    public sealed class Profile
    {
        public const int MaxDocumentBytes = 64 * 1024;
        private const string BeforeImportFile = "records.before-import.cfg";
        private static readonly UTF8Encoding Utf8 = new UTF8Encoding(false, true);
        private readonly Dictionary<string, Dictionary<string, string>> sections;
        public long Best { get; set; }
        public long SprintBest { get; set; }
        public long Credits { get; set; }
        public long Runs { get; set; }
        public string CheckpointOwner { get; set; }
        public string LastSettledRunId { get; set; }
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
            CheckpointOwner = ReadGuid("meta", "checkpoint_owner");
            LastSettledRunId = ReadGuid("records", "settled_run_id");
            Kills = Number("records", "kills");
            HunterLevel = (int)Math.Clamp(Number("awakening", "level", 1), 1, 1000);
            HunterXp = (int)Math.Min(Number("awakening", "xp"),
                Math.Max(HunterLevel * 100, EconomyRules.HunterThreshold(HunterLevel)) - 1);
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
                using var reader = File.OpenText(path);
                return TryParse(reader, catalog, false, out profile);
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

        public static bool TryReadDocument(byte[] document, Catalog catalog, out Profile profile)
        {
            profile = null;
            if (document == null || document.Length == 0 || document.Length > MaxDocumentBytes)
                return false;
            try
            {
                string text = Utf8.GetString(document).TrimStart('\ufeff');
                if (text.Any(character => char.IsControl(character) &&
                    character != '\r' && character != '\n' && character != '\t'))
                    return false;
                using var reader = new StringReader(text);
                return TryParse(reader, catalog, true, out profile);
            }
            catch (DecoderFallbackException)
            {
                return false;
            }
        }

        private static bool TryParse(TextReader reader, Catalog catalog, bool import, out Profile profile)
        {
            profile = null;
            var sections = new Dictionary<string, Dictionary<string, string>>();
            Dictionary<string, string> current = null;
            string original;
            while ((original = reader.ReadLine()) != null)
            {
                string line = original.Trim();
                if (line.Length == 0 || line.StartsWith(";") || line.StartsWith("#"))
                    continue;
                if (line.StartsWith("[") && line.EndsWith("]"))
                {
                    string name = line.Substring(1, line.Length - 2);
                    if (import && (name.Length == 0 || sections.ContainsKey(name)))
                        return false;
                    current = new Dictionary<string, string>();
                    sections[name] = current;
                    continue;
                }
                int separator = line.IndexOf('=');
                if (separator <= 0 || separator == line.Length - 1 || current == null)
                    return false;
                string key = line.Substring(0, separator).Trim();
                if (import && (key.Length == 0 || current.ContainsKey(key)))
                    return false;
                current[key] = line.Substring(separator + 1).Trim();
            }
            if (!sections.TryGetValue("records", out var records) ||
                !records.TryGetValue("best", out string best) || !TryInteger(best, out long record) ||
                (import && record < 0))
                return false;
            var parsed = new Profile(sections, catalog, false);
            if (import && !parsed.ValidDocumentFields(catalog))
                return false;
            profile = parsed;
            return true;
        }

        public static Profile Load(string path, Catalog catalog)
        {
            if (TryRead(path, catalog, out Profile primary))
                return primary;
            return TryRead(BackupPath(path), catalog, out Profile backup) ? backup : New(catalog);
        }

        public byte[] ExportDocument()
        {
            WriteFields();
            var text = new StringBuilder();
            foreach (var section in sections)
            {
                text.Append('[').Append(section.Key).Append("]\n");
                foreach (var entry in section.Value)
                    text.Append(entry.Key).Append('=').Append(entry.Value).Append('\n');
                text.Append('\n');
            }
            return Utf8.GetBytes(text.ToString());
        }

        public bool TrySave(string path, Catalog catalog) => TrySave(path, catalog, BackupPath(path));

        public bool TryInstall(string path, Catalog catalog, Profile active)
        {
            if (!TryRead(path, catalog, out _) && !active.TrySave(path, catalog))
                return false;
            return TrySave(path, catalog, BeforeImportPath(path));
        }

        public static bool TryReadBeforeImport(string path, Catalog catalog, out Profile profile) =>
            TryRead(BeforeImportPath(path), catalog, out profile);

        private bool TrySave(string path, Catalog catalog, string backup)
        {
            string temporary = path + ".tmp";
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path)));
                byte[] snapshot = ExportDocument();
                using (var file = new FileStream(temporary, FileMode.Create, FileAccess.Write, FileShare.None))
                {
                    file.Write(snapshot,0,snapshot.Length);
                    file.Flush(true);
                }
                if (TryRead(path, catalog, out _))
                    File.Replace(temporary, path, backup);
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
            long experience = (long)HunterXp + Math.Max(0, amount);
            while (HunterLevel < EconomyRules.MaxHunterLevel && experience >= EconomyRules.HunterThreshold(HunterLevel))
            {
                experience -= EconomyRules.HunterThreshold(HunterLevel);
                HunterLevel++;
                Points = Math.Min(EconomyRules.MaxStatPoints, Points + 3);
            }
            HunterXp = (int)Math.Min(experience, EconomyRules.HunterThreshold(HunterLevel) - 1);
        }

        public long QuestTarget(int index) => EconomyRules.QuestTarget(index, QuestTiers[index]);
        public int QuestCredits(int index) => EconomyRules.QuestCredits(index, QuestTiers[index]);
        public int QuestXp(int index) => EconomyRules.QuestXp(index, QuestTiers[index]);

        public bool TryClaimQuest(int index, Func<bool> save)
        {
            if (index < 0 || index >= EconomyRules.QuestCount ||
                QuestTiers[index] >= EconomyRules.MaxQuestTier || QuestProgress[index] < QuestTarget(index))
                return false;
            long target = QuestTarget(index);
            int previousLevel = HunterLevel, previousXp = HunterXp, previousPoints = Points;
            long previousCredits = Credits;
            AddHunterExperience(QuestXp(index));
            Credits = EconomyRules.AddBounded(Credits, QuestCredits(index));
            QuestTiers[index]++;
            QuestProgress[index] -= target;
            if (save()) return true;
            Credits = previousCredits;
            QuestTiers[index]--;
            QuestProgress[index] += target;
            HunterLevel = previousLevel;
            HunterXp = previousXp;
            Points = previousPoints;
            return false;
        }

        public bool TrySelectHero(HeroSpec hero, Func<bool> save)
        {
            int before = Selected;
            if (Owned.Contains(hero.id))
            {
                if (Selected == hero.id) return true;
                Selected = hero.id;
                if (save()) return true;
                Selected = before;
                return false;
            }
            int cost = EconomyRules.HeroPrice(hero);
            if (Credits < cost) return false;
            Owned.Add(hero.id);
            Selected = hero.id;
            if (TrySpend(cost, save)) return true;
            Owned.Remove(hero.id);
            Selected = before;
            return false;
        }

        public bool TryRaiseStat(int stat, Func<bool> save)
        {
            if (stat < 0 || stat >= Stats.Length || Points <= 0 || Stats[stat] >= EconomyRules.StatCap(stat))
                return false;
            Points--;
            Stats[stat]++;
            if (save()) return true;
            Stats[stat]--;
            Points++;
            return false;
        }

        private void WriteFields()
        {
            Set("records", "best", Best);
            Set("records", "sprint", SprintBest);
            Set("records", "credits", Credits);
            Set("records", "runs", Runs);
            if (Guid.TryParseExact(LastSettledRunId,"N",out _))
                Set("records", "settled_run_id", LastSettledRunId);
            if (Guid.TryParseExact(CheckpointOwner,"N",out _))
                Set("meta", "checkpoint_owner", CheckpointOwner);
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

        private static string BeforeImportPath(string path) => Path.Combine(Path.GetDirectoryName(path) ?? "", BeforeImportFile);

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

        private string ReadGuid(string section, string key) =>
            Guid.TryParseExact(Get(section,key),"N",out Guid id) ? id.ToString("N") : "";

        private long Number(string section, string key, long fallback = 0)
        {
            return TryInteger(Get(section, key), out long value)
                ? Math.Max(0, value) : fallback;
        }

        private long[] Vector(string section, string key, int length, long limit)
        {
            long[] values = ParseArray(Get(section, key));
            return values.Length == length ? values.Select(value => Math.Clamp(value, 0, limit)).ToArray() : new long[length];
        }

        private bool ValidDocumentFields(Catalog catalog)
        {
            string version = Get("meta", "version");
            return (version.Length == 0 || (TryInteger(version, out long parsed) && parsed >= 1 && parsed <= 4))
                && ValidNumbers("records", "best", "sprint", "credits", "runs", "kills")
                && ValidNumbers("collection", "selected")
                && ValidNumbers("awakening", "level", "xp", "points")
                && ValidArray("collection", "owned", -1)
                && ValidArray("awakening", "stats", 5)
                && ValidArray("quests", "progress", 3)
                && ValidArray("quests", "tiers", 3)
                && ValidArray("gates", "wins", catalog.gateLevels.Length);
        }

        private bool ValidNumbers(string section, params string[] keys)
        {
            foreach (string key in keys)
            {
                string raw = Get(section, key);
                if (raw.Length != 0 && (!TryInteger(raw, out long number) || number < 0))
                    return false;
            }
            return true;
        }

        private bool ValidArray(string section, string key, int length)
        {
            string raw = Get(section, key);
            return raw.Length == 0 || (TryArray(raw, out long[] values) &&
                (length < 0 || values.Length == length) && values.All(value => value >= 0));
        }

        private static bool TryInteger(string value, out long number) =>
            long.TryParse(value, NumberStyles.Integer, CultureInfo.InvariantCulture, out number);

        private static long[] ParseArray(string value) =>
            TryArray(value, out long[] parsed) ? parsed : Array.Empty<long>();

        private static bool TryArray(string value, out long[] parsed)
        {
            parsed = Array.Empty<long>();
            const string typed = "Array[int](";
            if (value.StartsWith(typed, StringComparison.Ordinal) && value.EndsWith(")"))
                value = value.Substring(typed.Length, value.Length - typed.Length - 1).Trim();
            if (value.Length < 2 || value[0] != '[' || value[value.Length - 1] != ']')
                return false;
            string body = value.Substring(1, value.Length - 2).Trim();
            if (body.Length == 0) return true;
            string[] entries = body.Split(',');
            var result = new long[entries.Length];
            for (int i = 0; i < entries.Length; i++)
                if (!TryInteger(entries[i], out result[i]))
                    return false;
            parsed = result;
            return true;
        }
    }
}

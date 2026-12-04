using System;
using System.IO;
using OneMore.Core;
using UnityEngine;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        [Serializable]
        private sealed class SavedRun
        {
            public string owner;
            public RunCheckpoint checkpoint;
        }

        private RunCheckpointStore checkpointStore;
        private SavedRun pendingCheckpoint;
        private float nextCheckpointAt;
        private bool checkpointWarning;
        private bool preserveCheckpointBackup;
        private const float CheckpointInterval = 4f;

        private void OpenCheckpointStore()
        {
            checkpointStore = new RunCheckpointStore(Path.Combine(Path.GetDirectoryName(profilePath), "active-run.save"));
            pendingCheckpoint = null;
            preserveCheckpointBackup = false;
            foreach (string text in checkpointStore.ReadCandidates())
            {
                SavedRun candidate = null;
                try { candidate = JsonUtility.FromJson<SavedRun>(text); }
                catch (ArgumentException) { }
                if (candidate?.checkpoint != null && !string.IsNullOrEmpty(profile.CheckpointOwner) &&
                    string.Equals(candidate.owner, profile.CheckpointOwner, StringComparison.Ordinal) &&
                    !string.Equals(candidate.checkpoint.runId, profile.LastSettledRunId, StringComparison.Ordinal) &&
                    RestoreCandidate(candidate, out _, out _))
                {
                    pendingCheckpoint = candidate;
                    break;
                }
                preserveCheckpointBackup = true;
            }
        }

        private bool RestoreCandidate(SavedRun saved, out RunSimulation restored, out ArenaLayout terrain)
        {
            restored = null;
            terrain = null;
            var data = saved.checkpoint;
            if (data.biome < 0 || data.biome >= catalog.biomes.Length) return false;
            ArenaLayout authored = (data.usesArena || data.usesSpawnLayout) ? MapLayout(data.biome,true) : null;
            if ((data.usesArena || data.usesSpawnLayout) && authored == null) return false;
            terrain = data.usesArena ? authored : null;
            return RunSimulation.TryRestore(data,catalog,profile,terrain,data.usesSpawnLayout ? authored : null,out restored);
        }

        private bool EnsureCheckpointOwner()
        {
            if (!string.IsNullOrEmpty(profile.CheckpointOwner)) return true;
            profile.CheckpointOwner = Guid.NewGuid().ToString("N");
            if (Save()) return true;
            profile.CheckpointOwner = "";
            return false;
        }

        private void SaveCheckpoint(RunSimulation current)
        {
            if (checkpointStore == null || current == null) return;
            nextCheckpointAt = Time.realtimeSinceStartup + CheckpointInterval;
            if (EnsureCheckpointOwner())
            {
                var snapshot = new SavedRun {owner = profile.CheckpointOwner, checkpoint = current.CaptureCheckpoint()};
                if (checkpointStore.Write(JsonUtility.ToJson(snapshot), preserveCheckpointBackup))
                {
                    pendingCheckpoint = snapshot;
                    checkpointWarning = false;
                    preserveCheckpointBackup = false;
                    return;
                }
            }
            if (!checkpointWarning)
            {
                checkpointWarning = true;
                Debug.LogWarning("ONE MORE: active run checkpoint could not be written; last valid checkpoint kept.");
                ShowNotice("НЕ УДАЛОСЬ ОБНОВИТЬ КОНТРОЛЬНУЮ ТОЧКУ");
            }
        }

        private bool DiscardCheckpoint()
        {
            if (checkpointStore != null && !checkpointStore.Clear()) return false;
            pendingCheckpoint = null;
            preserveCheckpointBackup = false;
            return true;
        }

        private void ResumeCheckpoint()
        {
            if (pendingCheckpoint == null || !RestoreCandidate(pendingCheckpoint,out var restored,out var arena))
            {
                lastResult = "Не удалось восстановить контрольную точку";
                OpenCheckpointStore();
                ShowMenu();
                return;
            }
            biome = restored.Biome;
            if (restored.Finished)
            {
                SaveFinishedRun(restored);
                return;
            }
            restored.Paused = !restored.Choosing;
            InitRunWorld(restored,arena,true);
        }

        private void ConfirmReplaceCheckpoint(RunMode mode, int gate)
        {
            NewPage(true);
            Section("ЗАБЕГ / КОНТРОЛЬНАЯ ТОЧКА","Начать заново?","Новый забег заменит сохранённый");
            Button("Продолжить сохранённый",325,ResumeCheckpoint,true);
            Button("Удалить сохранённый и начать",419,() =>
            {
                if (DiscardCheckpoint()) StartRun(mode,gate);
                else
                {
                    lastResult = "Не удалось удалить контрольную точку";
                    ShowMenu();
                }
            });
            Back("В штаб", ShowMenu);
        }

        private void OnApplicationQuit()
        {
            if (run != null) SaveCheckpoint(run);
        }
    }
}

using System;
using System.Collections;
using System.IO;
using System.Linq;
using System.Reflection;
using NUnit.Framework;
using UnityEngine;
using UnityEngine.SceneManagement;
using UnityEngine.TestTools;
using UnityEngine.UI;

namespace OneMore.PlayModeTests
{
    [UnityPlatform(RuntimePlatform.LinuxEditor, RuntimePlatform.OSXEditor, RuntimePlatform.WindowsEditor)]
    public sealed class RunLoopSmoke : IPrebuildSetup, IPostBuildCleanup
    {
        private const string ScenePath = "Assets/Scenes/OneMorePlayMode.unity";
        private const string SaveDirectoryVariable = "ONE_MORE_PLAYMODE_SAVE_DIR";
        private const string ArenaPreference = "arenas-blender";
        private string saveDirectory, oldSaveDirectory;
        private bool hadArenaPreference;
        private int oldArenaPreference;

        // The build setup is in Unity's predefined editor assembly, which test assemblies cannot reference.
        public void Setup()
        {
            var editor = Type.GetType("OneMore.Editor.PrepareProject, Assembly-CSharp-Editor", throwOnError: true);
            var prepare = editor.GetMethod("ConfigurePlayMode", BindingFlags.NonPublic | BindingFlags.Static);
            Assert.That(prepare, Is.Not.Null, "The shared Unity scene preparation method is missing.");
            prepare.Invoke(null, null);
        }

        public void Cleanup()
        {
#if UNITY_EDITOR
            if (UnityEditor.AssetDatabase.LoadAssetAtPath<UnityEditor.SceneAsset>(ScenePath))
                UnityEditor.AssetDatabase.DeleteAsset(ScenePath);
#endif
        }

        [UnitySetUp]
        public IEnumerator CreateTestProfile()
        {
            oldSaveDirectory = Environment.GetEnvironmentVariable(SaveDirectoryVariable);
            saveDirectory = Directory.CreateDirectory(Path.Combine(Path.GetTempPath(), "one-more-playmode-" + Guid.NewGuid().ToString("N"))).FullName;
            Environment.SetEnvironmentVariable(SaveDirectoryVariable, saveDirectory);
            hadArenaPreference = PlayerPrefs.HasKey(ArenaPreference);
            oldArenaPreference = PlayerPrefs.GetInt(ArenaPreference);
            PlayerPrefs.SetInt(ArenaPreference, 1);
            yield return LoadGame();
        }

        [UnityTearDown]
        public IEnumerator DeleteTestProfile()
        {
            if (saveDirectory == null) yield break;
            var gameScene = SceneManager.GetSceneByPath(ScenePath);
            if (gameScene.IsValid() && gameScene.isLoaded)
            {
                SceneManager.SetActiveScene(SceneManager.CreateScene("ONE MORE Play Mode teardown"));
                yield return SceneManager.UnloadSceneAsync(gameScene);
            }
            if (hadArenaPreference) PlayerPrefs.SetInt(ArenaPreference, oldArenaPreference);
            else PlayerPrefs.DeleteKey(ArenaPreference);
            Environment.SetEnvironmentVariable(SaveDirectoryVariable, oldSaveDirectory);
            Directory.Delete(saveDirectory, recursive: true);
        }

        [UnityTest]
        public IEnumerator DepotSprintRestoresBackupAfterSceneReload()
        {
            var game = GameObject.Find("ONE MORE");
            Assert.That(game, Is.Not.Null);
            game.SendMessage("OnApplicationPause", false);

            Press("Режим");
            Press("60 секунд");
            Press("Арена");
            Press("Город / Девятое депо");
            Press("Начать забег");
            FindButton("Пауза");

            string checkpointPath = Path.Combine(saveDirectory, "active-run.save");
            var first = ReadCheckpoint(checkpointPath);
            Assert.That(first.mode, Is.EqualTo(1), "Expected a 60-second sprint.");
            Assert.That(first.biome, Is.EqualTo(1), "Expected Depot Nine.");
            Assert.That(first.usesArena && first.usesSpawnLayout, Is.True);
            Assert.That(first.paused, Is.False);

            // Wait for the normal autosave before generating a separate checkpoint via app pause.
            var automatic = first;
            float deadline = Time.realtimeSinceStartup + 10f;
            while (automatic.elapsed <= first.elapsed && Time.realtimeSinceStartup < deadline)
            {
                yield return null;
                automatic = ReadCheckpoint(checkpointPath);
            }
            Assert.That(automatic.elapsed, Is.GreaterThan(first.elapsed), "The live run did not autosave.");
            Assert.That(automatic.runId, Is.EqualTo(first.runId));

            game.SendMessage("OnApplicationPause", true);
            Assert.That(ReadCheckpoint(checkpointPath).paused, Is.True);
            game.SendMessage("OnApplicationPause", false);
            Press("Продолжить");
            FindButton("Пауза");

            Press("Пауза");
            var fallback = ReadCheckpoint(checkpointPath + ".backup");
            Assert.That(fallback.paused, Is.True);
            File.WriteAllText(checkpointPath, "broken test checkpoint");
            yield return LoadGame();

            Press("Продолжить");
            var restored = ReadCheckpoint(checkpointPath);
            Assert.That(restored.runId, Is.EqualTo(fallback.runId));
            Assert.That(restored.elapsed, Is.EqualTo(fallback.elapsed));
            Assert.That(restored.x, Is.EqualTo(fallback.x));
            Assert.That(restored.z, Is.EqualTo(fallback.z));
            Assert.That(restored.paused, Is.True);
            Press("Продолжить");
            FindButton("Пауза");
        }

        private static IEnumerator LoadGame()
        {
            LogAssert.Expect(LogType.Log, "ONEMORE_MENU_READY");
#if UNITY_EDITOR
            yield return UnityEditor.SceneManagement.EditorSceneManager.LoadSceneAsyncInPlayMode(
                ScenePath, new LoadSceneParameters(LoadSceneMode.Single));
#else
            yield return SceneManager.LoadSceneAsync(ScenePath);
#endif
        }

        private static Button FindButton(string name)
        {
            var button = UnityEngine.Object.FindObjectsByType<Button>(FindObjectsSortMode.None)
                .SingleOrDefault(candidate => candidate.name == name);
            Assert.That(button, Is.Not.Null, $"The active page is missing the '{name}' button.");
            Assert.That(button.IsInteractable(), Is.True, $"The '{name}' button is disabled.");
            return button;
        }

        private static void Press(string name) => FindButton(name).onClick.Invoke();

        private static Checkpoint ReadCheckpoint(string path)
        {
            string stored = File.ReadAllText(path);
            int payloadStart = stored.IndexOf('\n');
            Assert.That(payloadStart, Is.GreaterThan(0), "Checkpoint checksum header is missing.");
            var wrapper = JsonUtility.FromJson<SavedRun>(stored.Substring(payloadStart + 1));
            Assert.That(wrapper?.checkpoint?.runId, Is.Not.Null.And.Not.Empty);
            return wrapper.checkpoint;
        }

        [Serializable]
        private sealed class SavedRun
        {
            public Checkpoint checkpoint;
        }

        [Serializable]
        private sealed class Checkpoint
        {
            public string runId;
            public int mode, biome;
            public float elapsed, x, z;
            public bool paused, usesArena, usesSpawnLayout;
        }
    }
}

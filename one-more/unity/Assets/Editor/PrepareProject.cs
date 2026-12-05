using System;
using System.IO;
using System.Linq;
using OneMore.Core;
using OneMore.UnityPort;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;
using UnityEngine.SceneManagement;

namespace OneMore.Editor
{
    public static class PrepareProject
    {
        private const string ModelPath = "Assets/Resources/OneMore/Models";
        internal const string ScenePath = "Assets/Scenes/OneMore.unity";
        private const string PlayModeScenePath = "Assets/Scenes/OneMorePlayMode.unity";
        private const string ResourcePath = "Assets/Resources/OneMore";

        [MenuItem("ONE MORE/Подготовить проект")]
        public static void Configure() => ConfigureProject(android: true);

        internal static void ConfigurePlayMode() => ConfigureProject(android: false);

        private static void ConfigureProject(bool android)
        {
            AssetDatabase.Refresh();
            VerifyGameResources();
            var surface = Shader.Find("Universal Render Pipeline/Lit");
            var tracer = Shader.Find("Sprites/Default");
            if (!surface || !tracer)
                throw new InvalidOperationException("The ONE MORE surface and shot shaders must exist before preparing the start scene.");
            if (android) ConfigureAndroid();
            PrepareRenderer();
            ConfigureModels();
            PlayerSettings.productName = "ONE MORE";
            PlayerSettings.bundleVersion = "0.2.9";
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.Portrait;
            var previousScene = SceneManager.GetActiveScene();
            var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene,
                android ? NewSceneMode.Single : NewSceneMode.Additive);
            try
            {
                SceneManager.SetActiveScene(scene);
                var game = new GameObject("ONE MORE").AddComponent<OneMoreGame>();
                var serialized = new SerializedObject(game);
                serialized.FindProperty("surfaceShader").objectReferenceValue = surface;
                serialized.FindProperty("tracerShader").objectReferenceValue = tracer;
                serialized.ApplyModifiedPropertiesWithoutUndo();
                Directory.CreateDirectory("Assets/Scenes");
                if (!EditorSceneManager.SaveScene(scene, android ? ScenePath : PlayModeScenePath))
                    throw new InvalidOperationException("Failed to save ONE MORE scene.");
                if (android) EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(ScenePath, true) };
            }
            finally
            {
                if (!android)
                {
                    if (previousScene.IsValid() && previousScene.isLoaded) SceneManager.SetActiveScene(previousScene);
                    EditorSceneManager.CloseScene(scene, true);
                }
            }
            AssetDatabase.SaveAssets();
        }

        private static void ConfigureAndroid()
        {
            var documentPlugin = AssetImporter.GetAtPath("Assets/Plugins/Android/ProfileDocuments.java") as PluginImporter;
            if (documentPlugin == null)
                throw new InvalidOperationException("Android profile picker Java source was not imported.");
            documentPlugin.SetCompatibleWithAnyPlatform(false);
            documentPlugin.SetCompatibleWithEditor(false);
            documentPlugin.SetCompatibleWithPlatform(BuildTarget.Android, true);
            documentPlugin.SaveAndReimport();
            PlayerSettings.SetApplicationIdentifier(UnityEditor.Build.NamedBuildTarget.Android, "com.onemore.arcade.unity");
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel31;
            PlayerSettings.Android.targetSdkVersion = AndroidSdkVersions.AndroidApiLevel35;
            PlayerSettings.Android.bundleVersionCode = 11;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.Android, false);
            PlayerSettings.SetGraphicsAPIs(BuildTarget.Android, new[] { GraphicsDeviceType.OpenGLES3, GraphicsDeviceType.Vulkan });
        }

        private static void VerifyGameResources()
        {
            var source = AssetDatabase.LoadAssetAtPath<TextAsset>(ResourcePath + "/catalog.json");
            var catalog = source == null ? null : JsonUtility.FromJson<Catalog>(source.text);
            if (catalog == null || !catalog.IsPlayable())
                throw new InvalidOperationException("The ONE MORE catalog is missing or incomplete.");
            foreach (var hero in catalog.heroes)
                if (!AssetDatabase.LoadAssetAtPath<GameObject>(ModelPath + "/" + hero.model + ".fbx"))
                    throw new InvalidOperationException("The imported hero model is missing: " + hero.model);
            if (!AssetDatabase.LoadAssetAtPath<AudioClip>(ResourcePath + "/Imported/vega-signal.ogg"))
                throw new InvalidOperationException("The game soundtrack is missing.");
            string[] arenaDirs = { "Forest", "City", "Desert", "Glacier", "Volcano" };
            for (int i = 0; i < arenaDirs.Length; i++)
                VerifyArena(catalog, i, arenaDirs[i]);
        }

        private static void VerifyArena(Catalog catalog, int biome, string directory)
        {
            string path = ResourcePath + "/Arenas/" + directory + "/";
            var data = AssetDatabase.LoadAssetAtPath<TextAsset>(path + "layout.json");
            var layout = data ? JsonUtility.FromJson<ArenaLayout>(data.text) : null;
            if (layout == null || !layout.IsValid(biome, catalog.bounds) || !layout.SpawnsValid(catalog.bounds))
                throw new InvalidOperationException("Invalid environment layout: " + directory);
            foreach (string kit in layout.obstacles.Select(x => x.kit).Distinct())
            {
                var model = AssetDatabase.LoadAssetAtPath<GameObject>(path + kit + ".fbx");
                if (!model || model.GetComponentsInChildren<MeshRenderer>().Length != 1)
                    throw new InvalidOperationException("Expected one Blender mesh per environment module: " + kit);
            }
        }

        private static void PrepareRenderer()
        {
            Directory.CreateDirectory("Assets/Settings");
            const string rendererPath = "Assets/Settings/OneMoreRenderer.asset";
            const string pipelinePath = "Assets/Settings/OneMoreURP.asset";
            var data = AssetDatabase.LoadAssetAtPath<UniversalRendererData>(rendererPath);
            if (data == null)
            {
                data = ScriptableObject.CreateInstance<UniversalRendererData>();
                AssetDatabase.CreateAsset(data, rendererPath);
            }
            var pipeline = AssetDatabase.LoadAssetAtPath<UniversalRenderPipelineAsset>(pipelinePath);
            if (pipeline == null)
            {
                pipeline = UniversalRenderPipelineAsset.Create(data);
                AssetDatabase.CreateAsset(pipeline, pipelinePath);
            }
            pipeline.supportsHDR = true;
            pipeline.renderScale = 1f;
            pipeline.msaaSampleCount = 4;
            pipeline.shadowDistance = 58f;
            pipeline.shadowCascadeCount = 2;
            pipeline.cascade2Split = .35f;
            var pipelineSerialized = new SerializedObject(pipeline);
            var softShadows = pipelineSerialized.FindProperty("m_SoftShadowsSupported");
            if (softShadows != null) softShadows.boolValue = true;
            var mainShadowRes = pipelineSerialized.FindProperty("m_MainLightShadowmapResolution");
            if (mainShadowRes != null) mainShadowRes.intValue = 2048;
            var colorGrading = pipelineSerialized.FindProperty("m_ColorGradingMode");
            if (colorGrading != null) colorGrading.intValue = 1; // HighDynamicRange
            pipelineSerialized.ApplyModifiedPropertiesWithoutUndo();
            EditorUtility.SetDirty(pipeline);
            GraphicsSettings.defaultRenderPipeline = pipeline;
            QualitySettings.renderPipeline = pipeline;
        }

        private static void ConfigureModels()
        {
            var files = Directory.Exists(ModelPath) ? Directory.GetFiles(ModelPath, "*.fbx") : Array.Empty<string>();
            if (files.Length != 32)
                throw new InvalidOperationException("Run Tools/prepare_art.py to export all 32 models before opening the build scene.");
            foreach (string file in files)
            {
                string path = file.Replace(Path.DirectorySeparatorChar, '/');
                var importer = (ModelImporter)AssetImporter.GetAtPath(path);
                importer.materialImportMode = ModelImporterMaterialImportMode.ImportViaMaterialDescription;
                importer.animationType = ModelImporterAnimationType.Legacy;
                var clips = importer.defaultClipAnimations;
                foreach (var clip in clips)
                {
                    if (clip.name.Contains("|")) clip.name = clip.name.Split('|').Last();
                    clip.loopTime = clip.name == "Idle" || clip.name == "Walk" || clip.name == "Run";
                    clip.wrapMode = clip.loopTime ? WrapMode.Loop : WrapMode.Once;
                }
                if (clips.Length > 0) importer.clipAnimations = clips;
                importer.SaveAndReimport();
            }
            foreach (string hero in new[] { "vega", "fox", "amber", "north" })
            {
                string path = ModelPath + "/" + hero + ".fbx";
                string[] clips = AssetDatabase.LoadAllAssetsAtPath(path).OfType<AnimationClip>().Select(c => c.name).ToArray();
                if (!new[] { "Idle", "Walk", "Run", "Fire", "Hit", "Fall" }.All(clips.Contains))
                    throw new InvalidOperationException("Missing operator animation clips: " + hero);
            }
        }
    }
}

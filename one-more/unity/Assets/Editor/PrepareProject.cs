using System;
using System.IO;
using System.Linq;
using OneMore.UnityPort;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace OneMore.Editor
{
    public static class PrepareProject
    {
        private const string ModelPath = "Assets/Resources/OneMore/Models";
        private const string ScenePath = "Assets/Scenes/OneMore.unity";

        [MenuItem("ONE MORE/Подготовить проект")]
        public static void Configure()
        {
            PrepareRenderer();
            ConfigureModels();
            PlayerSettings.productName = "ONE MORE";
            PlayerSettings.bundleVersion = "0.2.9";
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.Portrait;
            PlayerSettings.SetApplicationIdentifier(UnityEditor.Build.NamedBuildTarget.Android, "com.onemore.arcade.unity");
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel34;
            PlayerSettings.Android.targetSdkVersion = AndroidSdkVersions.AndroidApiLevel35;
            PlayerSettings.Android.bundleVersionCode = 11;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.SetGraphicsAPIs(BuildTarget.Android, new[] { GraphicsDeviceType.Vulkan, GraphicsDeviceType.OpenGLES3 });
            var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
            new GameObject("ONE MORE").AddComponent<OneMoreGame>();
            Directory.CreateDirectory("Assets/Scenes");
            if (!EditorSceneManager.SaveScene(scene, ScenePath))
                throw new InvalidOperationException("Failed to save ONE MORE scene.");
            EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(ScenePath, true) };
            AssetDatabase.SaveAssets();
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
            pipeline.msaaSampleCount = 2;
            pipeline.shadowDistance = 56;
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

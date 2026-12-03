using System;
using System.IO;
using UnityEditor;
using UnityEditor.Build;
using UnityEditor.Build.Reporting;
using UnityEngine;

namespace OneMore.Editor
{
    public static class BuildAndroid
    {
        [MenuItem("ONE MORE/Собрать тестовый APK")]
        public static void Assemble()
        {
            if (EditorUserBuildSettings.activeBuildTarget != BuildTarget.Android)
                throw new BuildFailedException("Open the project with Android Build Support and -buildTarget Android.");
            PrepareProject.Configure();
            EditorUserBuildSettings.buildAppBundle = false;
            string directory = Path.GetFullPath(Path.Combine(Application.dataPath, "../Builds"));
            Directory.CreateDirectory(directory);
            string apk = Path.Combine(directory, "one-more-unity.apk");
            if (File.Exists(apk)) File.Delete(apk);
            var report = BuildPipeline.BuildPlayer(new BuildPlayerOptions
            {
                target = BuildTarget.Android,
                scenes = new[] { PrepareProject.ScenePath },
                locationPathName = apk
            });
            if (report.summary.result != BuildResult.Succeeded || !File.Exists(apk) || new FileInfo(apk).Length == 0)
                throw new BuildFailedException($"ONE MORE APK build ended with {report.summary.result}.");
        }
    }
}

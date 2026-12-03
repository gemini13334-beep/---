using System;
using UnityEngine;

namespace OneMore.UnityPort
{
    internal static class AndroidProfileDocuments
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        private const string Plugin = "game.onemore.unity.ProfileDocuments";
#endif

        public static bool Available => Application.platform == RuntimePlatform.Android;

        public static bool Open(byte[] document = null)
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer");
                using var activity = player.GetStatic<AndroidJavaObject>("currentActivity");
                using var picker = new AndroidJavaClass(Plugin);
                return document == null
                    ? picker.CallStatic<bool>("open", activity)
                    : picker.CallStatic<bool>("save", activity, Convert.ToBase64String(document));
            }
            catch (AndroidJavaException)
            {
                return false;
            }
#else
            return false;
#endif
        }

        public static bool IsPending()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using var picker = new AndroidJavaClass(Plugin);
                return picker.CallStatic<bool>("isPending");
            }
            catch (AndroidJavaException)
            {
                return false;
            }
#else
            return false;
#endif
        }

        public static string[] TakeResult()
        {
#if UNITY_ANDROID && !UNITY_EDITOR
            try
            {
                using var picker = new AndroidJavaClass(Plugin);
                return picker.CallStatic<string[]>("takeResult");
            }
            catch (AndroidJavaException)
            {
                return new[] { "unavailable", "" };
            }
#else
            return null;
#endif
        }
    }
}

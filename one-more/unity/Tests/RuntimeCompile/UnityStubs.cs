// Lightweight compile-time API surface stubs for Unity 6000.0 + URP 17 + uGUI 2.
// Used exclusively by OneMore.RuntimeCompile.csproj in CI to catch compile errors in Runtime/Editor scripts.
using System;
using System.Collections.Generic;

namespace UnityEngine
{
    public enum RuntimePlatform { Android, LinuxEditor, OSXEditor, WindowsEditor }
    public enum ScreenOrientation { Portrait }
    public enum CameraClearFlags { SolidColor }
    public enum LightType { Directional }
    public enum LightShadows { None, Hard, Soft }
    public enum FogMode { ExponentialSquared }
    public enum PrimitiveType { Cube }
    public enum TextureFormat { RGBA32 }
    public enum TextureWrapMode { Clamp }
    public enum FilterMode { Bilinear }
    public enum SpriteMeshType { FullRect }
    public enum FontStyle { Normal, Bold }
    public enum TextAnchor { MiddleLeft, MiddleCenter, MiddleRight }
    public enum KeyCode { Escape, RightArrow, LeftArrow, UpArrow, DownArrow, W, A, S, D }
    public enum TouchPhase { Began, Moved, Stationary, Ended, Canceled }
    public enum LineAlignment { View }
    public enum WrapMode { Once, Loop }
    public enum RenderMode { ScreenSpaceOverlay }

    [AttributeUsage(AttributeTargets.Field)]
    public sealed class SerializeField : Attribute { }

    public class Object
    {
        public string name { get; set; }
        public static implicit operator bool(Object o) => o != null;
        public static void Destroy(Object o) { }
        public static T Instantiate<T>(T original, Vector3 pos, Quaternion rot, Transform parent) where T : Object => original;
        public static T Instantiate<T>(T original, Transform parent, bool worldPositionStays) where T : Object => original;
    }

    public class ScriptableObject : Object
    {
        public static T CreateInstance<T>() where T : ScriptableObject, new() => new T();
    }

    public struct Vector2
    {
        public float x, y;
        public Vector2(float x, float y) { this.x = x; this.y = y; }
        public static Vector2 zero => new Vector2(0, 0);
        public static Vector2 one => new Vector2(1, 1);
        public float magnitude => MathF.Sqrt(x * x + y * y);
        public static float Distance(Vector2 a, Vector2 b) => MathF.Sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y));
        public static Vector2 ClampMagnitude(Vector2 v, float max) => v;
        public static Vector2 operator *(Vector2 v, float s) => new Vector2(v.x * s, v.y * s);
    }

    public struct Vector2Int
    {
        public int x, y;
        public Vector2Int(int x, int y) { this.x = x; this.y = y; }
        public static bool operator ==(Vector2Int a, Vector2Int b) => a.x == b.x && a.y == b.y;
        public static bool operator !=(Vector2Int a, Vector2Int b) => !(a == b);
        public override bool Equals(object o) => o is Vector2Int v && this == v;
        public override int GetHashCode() => HashCode.Combine(x, y);
    }

    public struct Vector3
    {
        public float x, y, z;
        public Vector3(float x, float y, float z) { this.x = x; this.y = y; this.z = z; }
        public static Vector3 zero => new Vector3(0, 0, 0);
        public static Vector3 one => new Vector3(1, 1, 1);
        public static Vector3 up => new Vector3(0, 1, 0);
        public static Vector3 forward => new Vector3(0, 0, 1);
        public float sqrMagnitude => x * x + y * y + z * z;
        public Vector3 normalized => this;
        public static Vector3 Cross(Vector3 a, Vector3 b) => zero;
        public static Vector3 Lerp(Vector3 a, Vector3 b, float t) => a;
        public static Vector3 ProjectOnPlane(Vector3 v, Vector3 n) => v;
        public static Vector3 operator +(Vector3 a, Vector3 b) => new Vector3(a.x + b.x, a.y + b.y, a.z + b.z);
        public static Vector3 operator -(Vector3 a, Vector3 b) => new Vector3(a.x - b.x, a.y - b.y, a.z - b.z);
        public static Vector3 operator *(Vector3 a, float s) => new Vector3(a.x * s, a.y * s, a.z * s);
    }

    public struct Vector4
    {
        public float x, y, z, w;
        public Vector4(float x, float y, float z, float w) { this.x = x; this.y = y; this.z = z; this.w = w; }
    }

    public struct Quaternion
    {
        public static Quaternion identity => default;
        public static Quaternion Euler(float x, float y, float z) => default;
        public static Quaternion LookRotation(Vector3 forward) => default;
        public static Quaternion Slerp(Quaternion a, Quaternion b, float t) => a;
        public static Vector3 operator *(Quaternion q, Vector3 v) => v;
    }

    public struct Color
    {
        public float r, g, b, a;
        public Color(float r, float g, float b, float a = 1f) { this.r = r; this.g = g; this.b = b; this.a = a; }
        public float maxColorComponent => MathF.Max(r, MathF.Max(g, b));
        public static Color white => new Color(1, 1, 1, 1);
        public static Color black => new Color(0, 0, 0, 1);
        public static Color gray => new Color(.5f, .5f, .5f, 1);
        public static Color grey => gray;
        public static Color clear => new Color(0, 0, 0, 0);
        public static Color Lerp(Color a, Color b, float t) => a;
        public static Color operator *(Color c, float s) => new Color(c.r * s, c.g * s, c.b * s, c.a);
        public static implicit operator Color(Color32 c) => new Color(c.r / 255f, c.g / 255f, c.b / 255f, c.a / 255f);
        public static implicit operator Color32(Color c) => new Color32((byte)(c.r * 255), (byte)(c.g * 255), (byte)(c.b * 255), (byte)(c.a * 255));
    }

    public struct Color32
    {
        public byte r, g, b, a;
        public Color32(byte r, byte g, byte b, byte a) { this.r = r; this.g = g; this.b = b; this.a = a; }
    }

    public struct Rect
    {
        public float xMin, yMin, xMax, yMax, width, height;
        public Rect(float x, float y, float w, float h) { xMin = x; yMin = y; width = w; height = h; xMax = x + w; yMax = y + h; }
        public bool Contains(Vector2 p) => true;
        public static bool operator ==(Rect a, Rect b) => a.xMin == b.xMin && a.yMin == b.yMin && a.width == b.width && a.height == b.height;
        public static bool operator !=(Rect a, Rect b) => !(a == b);
        public override bool Equals(object o) => o is Rect r && this == r;
        public override int GetHashCode() => HashCode.Combine(xMin, yMin, width, height);
    }

    public struct Bounds
    {
        public Vector3 center, min, size;
        public void Encapsulate(Bounds b) { }
    }

    public static class Mathf
    {
        public const float PI = MathF.PI;
        public static float Abs(float v) => MathF.Abs(v);
        public static float Sin(float v) => MathF.Sin(v);
        public static float Cos(float v) => MathF.Cos(v);
        public static float Sqrt(float v) => MathF.Sqrt(v);
        public static float Exp(float v) => MathF.Exp(v);
        public static float Max(float a, float b) => MathF.Max(a, b);
        public static int Max(int a, int b) => Math.Max(a, b);
        public static float Min(float a, float b) => MathF.Min(a, b);
        public static int Min(int a, int b) => Math.Min(a, b);
        public static float Clamp(float v, float a, float b) => Math.Clamp(v, a, b);
        public static int Clamp(int v, int a, int b) => Math.Clamp(v, a, b);
        public static float Clamp01(float v) => Math.Clamp(v, 0f, 1f);
        public static float Lerp(float a, float b, float t) => a + (b - a) * Clamp01(t);
        public static float InverseLerp(float a, float b, float v) => a == b ? 0f : Clamp01((v - a) / (b - a));
        public static float SmoothStep(float a, float b, float t) => Lerp(a, b, t);
        public static int CeilToInt(float v) => (int)MathF.Ceiling(v);
        public static int RoundToInt(float v) => (int)MathF.Round(v);
    }

    public static class Random { public static float Range(float a, float b) => a; }
    public static class ColorUtility { public static bool TryParseHtmlString(string s, out Color c) { c = Color.white; return true; } }
    public static class JsonUtility
    {
        public static T FromJson<T>(string s) => default;
        public static string ToJson(object o) => "{}";
    }

    public class Component : Object
    {
        public GameObject gameObject { get; } = new GameObject();
        public Transform transform { get; } = new Transform();
        public T GetComponent<T>() where T : Component => default;
        public T GetComponentInChildren<T>() where T : Component => default;
        public T[] GetComponentsInChildren<T>() where T : Component => Array.Empty<T>();
    }

    public class Behaviour : Component { public bool enabled { get; set; } }
    public class MonoBehaviour : Behaviour { }

    public class Transform : Component
    {
        public Transform parent { get; set; }
        public Vector3 position { get; set; }
        public Vector3 localPosition { get; set; }
        public Quaternion rotation { get; set; }
        public Quaternion localRotation { get; set; }
        public Vector3 localScale { get; set; }
        public Vector3 right => Vector3.one;
        public Vector3 forward => Vector3.forward;
        public void SetParent(Transform p, bool worldPositionStays = true) { }
        public void SetAsFirstSibling() { }
        public void LookAt(Vector3 target) { }
        public void Rotate(float x, float y, float z) { }
    }

    public class RectTransform : Transform
    {
        public enum Axis { Horizontal, Vertical }
        public Vector2 anchorMin { get; set; }
        public Vector2 anchorMax { get; set; }
        public Vector2 offsetMin { get; set; }
        public Vector2 offsetMax { get; set; }
        public Vector2 pivot { get; set; }
        public Vector2 anchoredPosition { get; set; }
        public Vector2 sizeDelta { get; set; }
        public Rect rect { get; }
        public void SetSizeWithCurrentAnchors(Axis a, float s) { }
    }

    public static class RectTransformUtility
    {
        public static bool ScreenPointToLocalPointInRectangle(RectTransform r, Vector2 p, Camera c, out Vector2 l) { l = p; return true; }
        public static bool RectangleContainsScreenPoint(RectTransform r, Vector2 p) => false;
    }

    public sealed class GameObject : Object
    {
        public Transform transform { get; } = new Transform();
        public bool activeSelf { get; }
        public GameObject() { }
        public GameObject(string name, params Type[] components) { this.name = name; }
        public T AddComponent<T>() where T : Component => default;
        public T GetComponent<T>() where T : Component => default;
        public T GetComponentInChildren<T>() where T : Component => default;
        public T[] GetComponentsInChildren<T>() where T : Component => Array.Empty<T>();
        public void SetActive(bool v) { }
        public static GameObject CreatePrimitive(PrimitiveType t) => new GameObject();
    }

    public sealed class Camera : Behaviour
    {
        public bool orthographic { get; set; }
        public float orthographicSize { get; set; }
        public CameraClearFlags clearFlags { get; set; }
        public Color backgroundColor { get; set; }
    }

    public sealed class AudioListener : Behaviour { }
    public sealed class AudioClip : Object
    {
        public static AudioClip Create(string name, int lengthSamples, int channels, int frequency, bool stream) => new AudioClip();
        public bool SetData(float[] data, int offsetSamples) => true;
    }

    public sealed class AudioSource : Behaviour
    {
        public AudioClip clip { get; set; }
        public bool loop { get; set; }
        public bool playOnAwake { get; set; }
        public float volume { get; set; }
        public float pitch { get; set; }
        public float spatialBlend { get; set; }
        public bool isPlaying { get; }
        public void Play() { }
        public void Stop() { }
        public void PlayOneShot(AudioClip c, float v = 1f) { }
    }

    public sealed class Light : Behaviour
    {
        public LightType type { get; set; }
        public LightShadows shadows { get; set; }
        public float intensity { get; set; }
        public float shadowStrength { get; set; }
        public float shadowBias { get; set; }
        public float shadowNormalBias { get; set; }
        public Color color { get; set; }
    }

    public sealed class Shader : Object { public static Shader Find(string name) => new Shader(); }

    public sealed class Material : Object
    {
        public Material(Shader s) { }
        public Color color { get; set; }
        public bool enableInstancing { get; set; }
        public Texture mainTexture { get; set; }
        public Vector2 mainTextureScale { get; set; }
        public void SetFloat(string name, float v) { }
        public void SetColor(string name, Color v) { }
        public void EnableKeyword(string k) { }
    }

    public class Texture : Object { public int width { get; } public int height { get; } public TextureWrapMode wrapMode { get; set; } public FilterMode filterMode { get; set; } }
    public sealed class Texture2D : Texture
    {
        public Texture2D(int w, int h, TextureFormat f, bool mip) { }
        public void SetPixels(Color[] c) { }
        public void SetPixels32(Color32[] c) { }
        public void Apply(bool mips, bool makeNoLongerReadable) { }
    }

    public sealed class Sprite : Object
    {
        public static Sprite Create(Texture2D t, Rect r, Vector2 p, float ppu, uint extrude, SpriteMeshType m, Vector4 border) => new Sprite();
    }

    public sealed class Font : Object { }
    public sealed class TextAsset : Object { public string text { get; } }
    public sealed class AnimationClip : Object { }
    public sealed class AnimationState : Object { }
    public sealed class Animation : Behaviour
    {
        public AnimationState this[string name] => null;
        public void CrossFade(string clip, float fade) { }
    }

    public sealed class Mesh : Object
    {
        public int subMeshCount { get; set; }
        public int vertexCount { get; }
        public Vector3[] vertices { get; set; }
        public Vector2[] uv { get; set; }
        public int[] triangles { get; set; }
        public void Clear() { }
        public void SetVertices(List<Vector3> v) { }
        public void SetTriangles(List<int> t, int s) { }
        public void RecalculateNormals() { }
    }

    public sealed class MeshFilter : Component { public Mesh sharedMesh { get; set; } }
    public class Renderer : Component
    {
        public bool enabled { get; set; }
        public Material sharedMaterial { get; set; }
        public Material[] sharedMaterials { get; set; }
        public Bounds bounds { get; }
        public Rendering.ShadowCastingMode shadowCastingMode { get; set; }
        public bool receiveShadows { get; set; }
    }
    public sealed class MeshRenderer : Renderer { }
    public sealed class LineRenderer : Renderer
    {
        public int positionCount { get; set; }
        public bool loop { get; set; }
        public bool useWorldSpace { get; set; }
        public LineAlignment alignment { get; set; }
        public float startWidth { get; set; }
        public float endWidth { get; set; }
        public Color startColor { get; set; }
        public Color endColor { get; set; }
        public void SetPosition(int i, Vector3 p) { }
    }

    public class Collider : Component { public bool enabled { get; set; } }
    public sealed class BoxCollider : Collider { public Vector3 center { get; set; } public Vector3 size { get; set; } }

    public sealed class Canvas : Behaviour
    {
        public RenderMode renderMode { get; set; }
        public static void ForceUpdateCanvases() { }
    }

    public struct Touch { public int fingerId; public Vector2 position; public TouchPhase phase; }
    public static class Input
    {
        public static int touchCount => 0;
        public static Touch GetTouch(int i) => default;
        public static bool GetKey(KeyCode k) => false;
        public static bool GetKeyDown(KeyCode k) => false;
    }

    public static class Screen
    {
        public static int width => 720;
        public static int height => 1280;
        public static float dpi => 320f;
        public static Rect safeArea => new Rect(0, 0, 720, 1280);
        public static ScreenOrientation orientation { get; set; }
    }

    public static class Time
    {
        public static float time => 0f;
        public static float deltaTime => .016f;
        public static float unscaledTime => 0f;
        public static float unscaledDeltaTime => .016f;
        public static float realtimeSinceStartup => 0f;
    }

    public static class Application
    {
        public static RuntimePlatform platform => RuntimePlatform.LinuxEditor;
        public static int targetFrameRate { get; set; }
        public static string persistentDataPath => "/tmp";
        public static string dataPath => "/tmp";
    }

    public static class PlayerPrefs
    {
        public static int GetInt(string k, int d = 0) => d;
        public static float GetFloat(string k, float d = 0f) => d;
        public static void SetInt(string k, int v) { }
        public static void Save() { }
    }

    public static class Resources
    {
        public static T Load<T>(string path) where T : Object => default;
        public static T GetBuiltinResource<T>(string path) where T : Object => default;
    }

    public static class RenderSettings
    {
        public static Rendering.AmbientMode ambientMode { get; set; }
        public static Color ambientLight { get; set; }
        public static Color ambientSkyColor { get; set; }
        public static Color ambientEquatorColor { get; set; }
        public static Color ambientGroundColor { get; set; }
        public static bool fog { get; set; }
        public static FogMode fogMode { get; set; }
        public static Color fogColor { get; set; }
        public static float fogDensity { get; set; }
    }

    public static class QualitySettings { public static Rendering.RenderPipelineAsset renderPipeline { get; set; } }
    public static class Debug
    {
        public static void Log(object m) { }
        public static void LogWarning(object m) { }
        public static void LogError(object m) { }
    }
}

namespace UnityEngine.Rendering
{
    public enum AmbientMode { Skybox, Trilight, Flat }
    public enum ShadowCastingMode { Off, On }
    public enum GraphicsDeviceType { OpenGLES3, Vulkan }
    public class RenderPipelineAsset : ScriptableObject { }
    public static class GraphicsSettings { public static RenderPipelineAsset defaultRenderPipeline { get; set; } }

    public class VolumeParameter<T> { public bool overrideState; public T value; }
    public class VolumeComponent : ScriptableObject { public bool active { get; set; } }
    public sealed class VolumeProfile : ScriptableObject
    {
        public T Add<T>(bool overrides = false) where T : VolumeComponent, new() => new T();
    }
    public sealed class Volume : Behaviour
    {
        public bool isGlobal { get; set; }
        public float priority { get; set; }
        public VolumeProfile profile { get; set; }
    }
}

namespace UnityEngine.Rendering.Universal
{
    public enum AntialiasingMode { None, FastApproximateAntialiasing }
    public enum TonemappingMode { None, Neutral, ACES }
    public sealed class UniversalRendererData : ScriptableObject { }
    public sealed class UniversalRenderPipelineAsset : Rendering.RenderPipelineAsset
    {
        public bool supportsHDR { get; set; }
        public float renderScale { get; set; }
        public int msaaSampleCount { get; set; }
        public float shadowDistance { get; set; }
        public int shadowCascadeCount { get; set; }
        public float cascade2Split { get; set; }
        public static UniversalRenderPipelineAsset Create(UniversalRendererData d) => new UniversalRenderPipelineAsset();
    }
    public sealed class UniversalAdditionalCameraData : Component
    {
        public bool renderPostProcessing { get; set; }
        public AntialiasingMode antialiasing { get; set; }
    }
    public sealed class Tonemapping : Rendering.VolumeComponent { public Rendering.VolumeParameter<TonemappingMode> mode = new Rendering.VolumeParameter<TonemappingMode>(); }
    public sealed class Bloom : Rendering.VolumeComponent
    {
        public Rendering.VolumeParameter<float> threshold = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<float> intensity = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<float> scatter = new Rendering.VolumeParameter<float>();
    }
    public sealed class ColorAdjustments : Rendering.VolumeComponent
    {
        public Rendering.VolumeParameter<float> postExposure = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<float> contrast = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<float> saturation = new Rendering.VolumeParameter<float>();
    }
    public sealed class Vignette : Rendering.VolumeComponent
    {
        public Rendering.VolumeParameter<float> intensity = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<float> smoothness = new Rendering.VolumeParameter<float>();
        public Rendering.VolumeParameter<Color> color = new Rendering.VolumeParameter<Color>();
    }
}

namespace UnityEngine.EventSystems
{
    public sealed class EventSystem : Behaviour
    {
        public static EventSystem current { get; }
        public bool IsPointerOverGameObject(int id) => false;
    }
    public sealed class StandaloneInputModule : Behaviour { }
}

namespace UnityEngine.UI
{
    public class Graphic : Behaviour
    {
        public Color color { get; set; }
        public bool raycastTarget { get; set; }
        public RectTransform rectTransform { get; } = new RectTransform();
    }
    public sealed class Image : Graphic
    {
        public enum Type { Simple, Sliced }
        public Sprite sprite { get; set; }
        public Type type { get; set; }
    }
    public sealed class RawImage : Graphic { public Texture texture { get; set; } }
    public sealed class Text : Graphic
    {
        public Font font { get; set; }
        public int fontSize { get; set; }
        public FontStyle fontStyle { get; set; }
        public TextAnchor alignment { get; set; }
        public string text { get; set; }
        public bool resizeTextForBestFit { get; set; }
        public int resizeTextMinSize { get; set; }
        public int resizeTextMaxSize { get; set; }
    }
    public sealed class GraphicRaycaster : Behaviour { }
    public sealed class RectMask2D : Behaviour { }
    public sealed class AspectRatioFitter : Behaviour
    {
        public enum AspectMode { EnvelopeParent }
        public AspectMode aspectMode { get; set; }
        public float aspectRatio { get; set; }
    }
    public sealed class CanvasScaler : Behaviour
    {
        public enum ScaleMode { ScaleWithScreenSize }
        public enum ScreenMatchMode { Expand }
        public ScaleMode uiScaleMode { get; set; }
        public Vector2 referenceResolution { get; set; }
        public ScreenMatchMode screenMatchMode { get; set; }
    }
    public sealed class ScrollRect : Behaviour
    {
        public enum MovementType { Clamped }
        public RectTransform viewport { get; set; }
        public RectTransform content { get; set; }
        public bool horizontal { get; set; }
        public bool vertical { get; set; }
        public MovementType movementType { get; set; }
        public float decelerationRate { get; set; }
        public float scrollSensitivity { get; set; }
        public float verticalNormalizedPosition { get; set; }
    }
    public struct ColorBlock
    {
        public Color normalColor, highlightedColor, pressedColor, selectedColor, disabledColor;
        public float fadeDuration;
    }
    public sealed class UnityEvent { public void AddListener(Action a) { } }
    public sealed class Button : Behaviour
    {
        public bool interactable { get; set; }
        public Graphic targetGraphic { get; set; }
        public ColorBlock colors { get; set; }
        public UnityEvent onClick { get; } = new UnityEvent();
    }
}

namespace UnityEngine.SceneManagement
{
    public struct Scene { public bool IsValid() => true; public bool isLoaded => true; }
    public static class SceneManager
    {
        public static Scene GetActiveScene() => default;
        public static bool SetActiveScene(Scene s) => true;
    }
}

namespace UnityEditor
{
    public enum BuildTarget { Android }
    public enum UIOrientation { Portrait }
    public enum ScriptingImplementation { IL2CPP }
    public enum AndroidArchitecture { ARM64 }
    public enum AndroidSdkVersions { AndroidApiLevel31, AndroidApiLevel35 }
    public enum ModelImporterMaterialImportMode { ImportViaMaterialDescription }
    public enum ModelImporterAnimationType { Legacy }

    [AttributeUsage(AttributeTargets.Method)]
    public sealed class MenuItem : Attribute { public MenuItem(string path) { } }

    public static class EditorUtility { public static void SetDirty(UnityEngine.Object o) { } }
    public static class AssetDatabase
    {
        public static void Refresh() { }
        public static void SaveAssets() { }
        public static T LoadAssetAtPath<T>(string p) where T : UnityEngine.Object => default;
        public static UnityEngine.Object[] LoadAllAssetsAtPath(string p) => Array.Empty<UnityEngine.Object>();
        public static void CreateAsset(UnityEngine.Object o, string p) { }
    }

    public class AssetImporter : UnityEngine.Object
    {
        public static AssetImporter GetAtPath(string p) => null;
        public void SaveAndReimport() { }
    }
    public sealed class PluginImporter : AssetImporter
    {
        public void SetCompatibleWithAnyPlatform(bool v) { }
        public void SetCompatibleWithEditor(bool v) { }
        public void SetCompatibleWithPlatform(BuildTarget t, bool v) { }
    }
    public sealed class ModelImporterClipAnimation { public string name; public bool loopTime; public UnityEngine.WrapMode wrapMode; }
    public sealed class ModelImporter : AssetImporter
    {
        public ModelImporterMaterialImportMode materialImportMode { get; set; }
        public ModelImporterAnimationType animationType { get; set; }
        public ModelImporterClipAnimation[] defaultClipAnimations { get; }
        public ModelImporterClipAnimation[] clipAnimations { get; set; }
    }
    public sealed class SerializedProperty
    {
        public UnityEngine.Object objectReferenceValue { get; set; }
        public bool boolValue { get; set; }
        public int intValue { get; set; }
    }
    public sealed class SerializedObject
    {
        public SerializedObject(UnityEngine.Object o) { }
        public SerializedProperty FindProperty(string p) => null;
        public void ApplyModifiedPropertiesWithoutUndo() { }
    }
    public sealed class EditorBuildSettingsScene { public EditorBuildSettingsScene(string p, bool e) { } }
    public static class EditorBuildSettings { public static EditorBuildSettingsScene[] scenes { get; set; } }
    public static class EditorUserBuildSettings
    {
        public static BuildTarget activeBuildTarget { get; }
        public static bool buildAppBundle { get; set; }
    }
    public sealed class BuildPlayerOptions { public BuildTarget target; public string[] scenes; public string locationPathName; }
    public static class BuildPipeline { public static Build.Reporting.BuildReport BuildPlayer(BuildPlayerOptions o) => new Build.Reporting.BuildReport(); }
    public static class PlayerSettings
    {
        public static string productName { get; set; }
        public static string bundleVersion { get; set; }
        public static UIOrientation defaultInterfaceOrientation { get; set; }
        public static void SetApplicationIdentifier(Build.NamedBuildTarget t, string id) { }
        public static void SetScriptingBackend(Build.NamedBuildTarget t, ScriptingImplementation s) { }
        public static void SetUseDefaultGraphicsAPIs(BuildTarget t, bool v) { }
        public static void SetGraphicsAPIs(BuildTarget t, UnityEngine.Rendering.GraphicsDeviceType[] a) { }
        public static class Android
        {
            public static AndroidArchitecture targetArchitectures { get; set; }
            public static AndroidSdkVersions minSdkVersion { get; set; }
            public static AndroidSdkVersions targetSdkVersion { get; set; }
            public static int bundleVersionCode { get; set; }
        }
    }
}

namespace UnityEditor.Build
{
    public readonly struct NamedBuildTarget { public static NamedBuildTarget Android => default; }
    public sealed class BuildFailedException : Exception { public BuildFailedException(string m) : base(m) { } }
}

namespace UnityEditor.Build.Reporting
{
    public enum BuildResult { Succeeded, Failed }
    public sealed class BuildSummary { public BuildResult result; }
    public sealed class BuildReport { public BuildSummary summary = new BuildSummary(); }
}

namespace UnityEditor.SceneManagement
{
    public enum NewSceneSetup { EmptyScene }
    public enum NewSceneMode { Single, Additive }
    public static class EditorSceneManager
    {
        public static UnityEngine.SceneManagement.Scene NewScene(NewSceneSetup s, NewSceneMode m) => default;
        public static bool SaveScene(UnityEngine.SceneManagement.Scene s, string p) => true;
        public static bool CloseScene(UnityEngine.SceneManagement.Scene s, bool r) => true;
    }
}

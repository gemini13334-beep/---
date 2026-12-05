using System.Collections.Generic;
using OneMore.Core;
using UnityEngine;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private static readonly string[] ArenaFolders = { "Forest", "City", "Desert", "Glacier", "Volcano" };
        private static readonly string[] ArenaNames = { "Лес / Кордон", "Город / Девятое депо",
            "Пустыня / Солнечный рубеж", "Ледник / Полярная станция", "Вулкан / Базальтовый узел" };

        private const string ArenaArtPreference = "arenas-blender";
        private static bool UsesBlenderArenas => PlayerPrefs.GetInt(ArenaArtPreference, 1) != 0;

        private static string ArenaPath(int biome) =>
            biome >= 0 && biome < ArenaFolders.Length ? "OneMore/Arenas/" + ArenaFolders[biome] + "/" : null;
        private static string ArenaName(int biome) =>
            UsesBlenderArenas && biome >= 0 && biome < ArenaNames.Length ? ArenaNames[biome] : null;
        private static readonly Dictionary<string, Color32> DepotColors = new Dictionary<string, Color32>
        {
            ["concrete"] = new Color32(139,145,137,255), ["dark"] = new Color32(47,64,69,255),
            ["sage"] = new Color32(75,121,107,255), ["rust"] = new Color32(151,76,51,255),
            ["amber"] = new Color32(219,156,62,255), ["steel"] = new Color32(85,106,108,255),
            ["ivory"] = new Color32(207,200,163,255), ["glass"] = new Color32(59,127,137,255),
            ["d_sand"] = new Color32(198,161,110,255), ["d_aged"] = new Color32(139,101,75,255),
            ["d_solar"] = new Color32(35,68,83,255), ["d_frame"] = new Color32(67,73,75,255),
            ["d_cloth"] = new Color32(123,128,96,255), ["d_rust"] = new Color32(172,105,66,255),
            ["d_mark"] = new Color32(228,203,148,255), ["d_glass"] = new Color32(76,133,136,255),
            ["f_wood"] = new Color32(115,86,68,255),
            ["f_end"] = new Color32(194,141,86,255),
            ["f_bark"] = new Color32(80,59,49,255),
            ["f_moss"] = new Color32(105,132,90,255),
            ["f_stone"] = new Color32(105,118,121,255),
            ["f_shale"] = new Color32(70,79,85,255),
            ["f_roof"] = new Color32(46,90,89,255),
            ["f_trim"] = new Color32(172,135,95,255),
            ["f_glass"] = new Color32(130,166,161,255),
            ["f_iron"] = new Color32(51,57,54,255),
            ["g_ice"] = new Color32(116,189,216,255),
            ["g_frost"] = new Color32(214,237,244,255),
            ["g_blue"] = new Color32(53,93,131,255),
            ["g_steel"] = new Color32(103,122,134,255),
            ["g_teal"] = new Color32(55,111,123,255),
            ["g_orange"] = new Color32(216,142,76,255),
            ["g_snow"] = new Color32(180,206,215,255),
            ["g_dark"] = new Color32(35,54,71,255),
            ["v_basalt"] = new Color32(57,60,69,255),
            ["v_shale"] = new Color32(83,83,97,255),
            ["v_ash"] = new Color32(114,102,106,255),
            ["v_steel"] = new Color32(67,81,91,255),
            ["v_dark"] = new Color32(36,43,51,255),
            ["v_copper"] = new Color32(135,82,67,255),
            ["v_heat"] = new Color32(226,122,54,255),
            ["v_mark"] = new Color32(211,173,116,255),
            ["v_glass"] = new Color32(105,94,106,255)
        };
        private readonly Dictionary<string, Material> depotMaterials = new Dictionary<string, Material>();
        private readonly Dictionary<int, ArenaLayout> layouts = new Dictionary<int, ArenaLayout>();
        private ArenaLayout activeArena;
        private Mesh roadPaintMesh;

        private ArenaLayout MapLayout(int index, bool forSpawns = false)
        {
            // The original look uses the original terrain and no added invisible blockers.
            if (!UsesBlenderArenas && !forSpawns) return null;
            string path = ArenaPath(index);
            if (path == null) return null;
            if (layouts.TryGetValue(index,out ArenaLayout cached)) return cached;
            var text = Resources.Load<TextAsset>(path + "layout");
            if (!text) return null;
            ArenaLayout layout = JsonUtility.FromJson<ArenaLayout>(text.text);
            if (layout == null || !layout.IsValid(index, catalog.bounds))
            {
                Debug.LogError("ONE MORE · invalid arena layout " + index);
                return null;
            }
            layouts[index] = layout;
            return layout;
        }

        private Material DepotMaterial(string imported)
        {
            string key = imported.ToLowerInvariant();
            int suffix = key.IndexOf('.');
            if (suffix >= 0) key = key.Substring(0,suffix);
            if (!DepotColors.TryGetValue(key,out Color32 color))
            {
                key = "steel";
                color = DepotColors[key];
            }
            if (!depotMaterials.TryGetValue(key,out Material result))
            {
                result = Surface(color);
                ConfigurePbrMaterial(result, key);
                depotMaterials[key] = result;
            }
            return result;
        }

        private float ArenaHeight(int biome,float x,float z) =>
            activeArena != null && biome == activeArena.biome
                ? activeArena.SurfaceHeight(x,z,catalog.bounds)
                : TerrainHeight.Sample(biome,x,z,catalog.bounds);

        private void BuildArena(ArenaLayout layout)
        {
            var root = new GameObject(ArenaName(layout.biome));
            string path = ArenaPath(layout.biome);
            root.transform.SetParent(world.transform, false);
            var kits = new Dictionary<string, GameObject>();
            foreach (var o in layout.obstacles)
            {
                if (!kits.TryGetValue(o.kit,out GameObject art))
                    kits[o.kit] = art = Resources.Load<GameObject>(path + o.kit);
                float y = ArenaHeight(layout.biome,o.x,o.z) - .10f;
                var entry = new GameObject(o.kit, typeof(BoxCollider));
                entry.transform.SetParent(root.transform, false);
                var collider = entry.GetComponent<BoxCollider>();
                // Gameplay uses these same X/Z extents; the deeper bottom covers sloped terrain.
                collider.center = new Vector3(0, (o.height - .65f) * .5f, 0);
                collider.size = new Vector3(o.width, o.height + .65f, o.depth);
                if (art)
                {
                    bool rotated = (o.kit == "cargo" && o.width > o.depth) ||
                        (o.kit == "barrier" && o.width < o.depth);
                    var fit = new GameObject("Blender visual").transform;
                    fit.SetParent(entry.transform,false);
                    var model = Instantiate(art,fit,false);
                    model.transform.localRotation = Quaternion.Euler(0, rotated ? 90 : 0, 0);
                    var renderers = model.GetComponentsInChildren<MeshRenderer>();
                    if (renderers.Length > 0)
                    {
                        Bounds bounds = renderers[0].bounds;
                        foreach (var r in renderers)
                        {
                            bounds.Encapsulate(r.bounds);
                            Material[] colors = r.sharedMaterials;
                            for (int i = 0; i < colors.Length; i++)
                                colors[i] = DepotMaterial(colors[i] ? colors[i].name : "steel");
                            r.sharedMaterials = colors;
                        }
                        model.transform.localPosition -= new Vector3(bounds.center.x,bounds.min.y,bounds.center.z);
                        fit.localScale = new Vector3(o.width / Mathf.Max(.001f,bounds.size.x),
                            o.height / Mathf.Max(.001f,bounds.size.y), o.depth / Mathf.Max(.001f,bounds.size.z));
                    }
                }
                else
                {
                    Debug.LogError("ONE MORE · missing art for " + o.kit);
                    var placeholder = GameObject.CreatePrimitive(PrimitiveType.Cube);
                    placeholder.transform.SetParent(entry.transform,false);
                    placeholder.transform.localPosition = Vector3.up * o.height * .5f;
                    placeholder.transform.localScale = new Vector3(o.width,o.height,o.depth);
                    placeholder.GetComponent<Collider>().enabled = false;
                    placeholder.GetComponent<MeshRenderer>().sharedMaterial = DepotMaterial("concrete");
                }
                entry.transform.localPosition = new Vector3(o.x,y,o.z);
                // Size the visible mesh first, then rotate the complete prop + collider together.
                entry.transform.localRotation = Quaternion.Euler(0, o.yaw, 0);
            }
            BuildArenaGroundDetails(root.transform,layout);
        }

        private void BuildArenaGroundDetails(Transform root,ArenaLayout layout)
        {
            int biome = layout.biome;
            var vertices = new List<Vector3>(840);
            var pale = new List<int>(420);
            var amber = new List<int>(420);
            void Strip(float x,float z,float width,float depth,int segments,List<int> indices,ArenaObstacle anchor = null)
            {
                for (int i = 0; i < segments; i++)
                {
                    float from = z + depth * ((float)i / segments - .5f);
                    float to = z + depth * ((float)(i+1) / segments - .5f);
                    Vector3 OnRoad(float px,float pz)
                    {
                        if (anchor != null)
                        {
                            var point = anchor.ToWorld(new System.Numerics.Vector2(px,pz));
                            px = point.X;
                            pz = point.Y;
                        }
                        return new Vector3(px,ArenaHeight(biome,px,pz) + .055f,pz);
                    }
                    int n = vertices.Count;
                    vertices.Add(OnRoad(x - width * .5f,from));
                    vertices.Add(OnRoad(x - width * .5f,to));
                    vertices.Add(OnRoad(x + width * .5f,from));
                    vertices.Add(OnRoad(x + width * .5f,to));
                    indices.Add(n); indices.Add(n+1); indices.Add(n+2);
                    indices.Add(n+2); indices.Add(n+1); indices.Add(n+3);
                }
            }
            string colorOne;
            string colorTwo;
            if (biome == 1)
            {
                colorOne = "ivory"; colorTwo = "amber";
                for (int i = -13; i < 15; i++) Strip(0,i*3,.135f,1.10f,1,pale);
                for (int side = -1; side <= 1; side += 2)
                    Strip(side*4,0,.094f,86,86,amber);
                for (int i = 0; i < 8; i++) Strip(-2.8f+i*.8f,5,.31f,1,1,pale);
            }
            else
            {
                colorOne = biome == 0 ? "f_wood" : biome == 2 ? "d_aged" : biome == 3 ? "g_snow" : "v_ash";
                colorTwo = biome == 0 ? "f_moss" : biome == 2 ? "d_mark" : biome == 3 ? "g_orange" : "v_mark";
                // Ground-level footing lines visually mark the least obvious box edges; no collision added.
                foreach (var o in layout.obstacles)
                {
                    if (o.kit == "moss_rock" || o.kit == "ice_shelf" || o.kit == "basalt") continue;
                    for (int side = -1; side <= 1; side += 2)
                    {
                        Strip(side*(o.width*.5f+.18f),0,.16f,o.depth+.36f,8,pale,o);
                        Strip(side*(o.width*.5f+.18f),o.depth*.36f,.20f,.28f,2,amber,o);
                    }
                }
            }
            roadPaintMesh = new Mesh { name = "ONE MORE · arena ground markings", subMeshCount = 2 };
            roadPaintMesh.SetVertices(vertices);
            roadPaintMesh.SetTriangles(pale,0);
            roadPaintMesh.SetTriangles(amber,1);
            roadPaintMesh.RecalculateNormals();
            var paint = new GameObject("Разметка",typeof(MeshFilter),typeof(MeshRenderer));
            paint.transform.SetParent(root,false);
            paint.GetComponent<MeshFilter>().sharedMesh = roadPaintMesh;
            paint.GetComponent<MeshRenderer>().sharedMaterials = new[] { DepotMaterial(colorOne), DepotMaterial(colorTwo) };
        }

        private void ClearDepot()
        {
            if (roadPaintMesh) Destroy(roadPaintMesh);
            roadPaintMesh = null;
            activeArena = null;
        }
    }
}

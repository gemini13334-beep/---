using System.Collections.Generic;
using OneMore.Core;
using UnityEngine;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private const string CityPath = "OneMore/Arenas/City/";
        private static readonly Dictionary<string, Color32> DepotColors = new Dictionary<string, Color32>
        {
            ["concrete"] = new Color32(139,145,137,255), ["dark"] = new Color32(47,64,69,255),
            ["sage"] = new Color32(75,121,107,255), ["rust"] = new Color32(151,76,51,255),
            ["amber"] = new Color32(219,156,62,255), ["steel"] = new Color32(85,106,108,255),
            ["ivory"] = new Color32(207,200,163,255), ["glass"] = new Color32(59,127,137,255)
        };
        private readonly Dictionary<string, Material> depotMaterials = new Dictionary<string, Material>();
        private ArenaLayout cityLayout;
        private Mesh roadPaintMesh;

        private ArenaLayout MapLayout(int index)
        {
            if (index != 1) return null;
            if (cityLayout != null) return cityLayout;
            var text = Resources.Load<TextAsset>(CityPath + "layout");
            if (!text) return null;
            ArenaLayout layout = JsonUtility.FromJson<ArenaLayout>(text.text);
            if (layout == null || !layout.IsValid(index, catalog.bounds))
            {
                Debug.LogError("ONE MORE · invalid Depot Nine layout.");
                return null;
            }
            cityLayout = layout;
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
                depotMaterials[key] = result = Surface(color);
            return result;
        }

        private void BuildDepot(ArenaLayout layout)
        {
            var root = new GameObject("Город · Девятое депо");
            root.transform.SetParent(world.transform, false);
            var kits = new Dictionary<string, GameObject>();
            foreach (var o in layout.obstacles)
            {
                if (!kits.TryGetValue(o.kit,out GameObject art))
                    kits[o.kit] = art = Resources.Load<GameObject>(CityPath + o.kit);
                float y = TerrainHeight.Sample(layout.biome,o.x,o.z,catalog.bounds) - .16f;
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
            }
            BuildDepotRoad(root.transform,layout.biome);
        }

        private void BuildDepotRoad(Transform root,int biome)
        {
            var vertices = new List<Vector3>(420);
            var pale = new List<int>(420);
            var amber = new List<int>(420);
            void Strip(float x,float z,float width,float depth,int segments,List<int> indices)
            {
                for (int i = 0; i < segments; i++)
                {
                    float from = z + depth * ((float)i / segments - .5f);
                    float to = z + depth * ((float)(i+1) / segments - .5f);
                    Vector3 OnRoad(float px,float pz) =>
                        new Vector3(px,TerrainHeight.Sample(biome,px,pz,catalog.bounds) + .043f,pz);
                    int n = vertices.Count;
                    vertices.Add(OnRoad(x - width * .5f,from));
                    vertices.Add(OnRoad(x - width * .5f,to));
                    vertices.Add(OnRoad(x + width * .5f,from));
                    vertices.Add(OnRoad(x + width * .5f,to));
                    indices.Add(n); indices.Add(n+1); indices.Add(n+2);
                    indices.Add(n+2); indices.Add(n+1); indices.Add(n+3);
                }
            }
            for (int i = -13; i < 15; i++) Strip(0,i*3,.135f,1.10f,1,pale);
            for (int side = -1; side <= 1; side += 2) Strip(side*4,0,.094f,86,86,amber);
            for (int i = 0; i < 8; i++) Strip(-2.8f+i*.8f,5,.31f,1,1,pale);
            roadPaintMesh = new Mesh { name = "Depot Nine · road paint", subMeshCount = 2 };
            roadPaintMesh.SetVertices(vertices);
            roadPaintMesh.SetTriangles(pale,0);
            roadPaintMesh.SetTriangles(amber,1);
            roadPaintMesh.RecalculateNormals();
            var paint = new GameObject("Разметка",typeof(MeshFilter),typeof(MeshRenderer));
            paint.transform.SetParent(root,false);
            paint.GetComponent<MeshFilter>().sharedMesh = roadPaintMesh;
            paint.GetComponent<MeshRenderer>().sharedMaterials = new[] { DepotMaterial("ivory"), DepotMaterial("amber") };
        }

        private void ClearDepot()
        {
            if (roadPaintMesh) Destroy(roadPaintMesh);
            roadPaintMesh = null;
        }
    }
}

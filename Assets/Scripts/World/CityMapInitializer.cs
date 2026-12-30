using UnityEngine;

namespace CityOpenWorld.World
{
    /// <summary>
    /// Walks the imported big_city_unity_map.glb hierarchy and adds MeshColliders
    /// to walkable and solid districts while skipping visual-only props.
    /// </summary>
    public class CityMapInitializer : MonoBehaviour
    {
        private static readonly string[] SolidGroups = new[]
        {
            "TerrainAndGround",
            "RoadsAndBridges",
            "DowntownSkyscrapers",
            "MidRiseDistrict",
            "CivicHall",
            "CentralPark",
            "WarehouseHarbor"
        };

        private void Awake()
        {
            SetupColliders();
        }

        [ContextMenu("Rebuild City Colliders")]
        public void SetupColliders()
        {
            int added = 0;
            foreach (var mf in GetComponentsInChildren<MeshFilter>(true))
            {
                if (mf.sharedMesh == null) continue;
                string pathName = mf.gameObject.name;
                string parentName = mf.transform.parent != null ? mf.transform.parent.name : "";

                bool shouldCollide = false;
                foreach (var g in SolidGroups)
                {
                    if (pathName.Contains(g) || parentName.Contains(g))
                    {
                        shouldCollide = true;
                        break;
                    }
                }

                if (shouldCollide && mf.GetComponent<Collider>() == null)
                {
                    var mc = mf.gameObject.AddComponent<MeshCollider>();
                    mc.sharedMesh = mf.sharedMesh;
                    added++;
                }
            }
            Debug.Log($"[CityMapInitializer] Added {added} MeshColliders to city map.");
        }
    }
}

using UnityEngine;

namespace CityOpenWorld.World
{
    /// <summary>
    /// Smooth Day / Sunset / Night atmosphere manager for mobile performance.
    /// </summary>
    public class DayNightCycle : MonoBehaviour
    {
        public Light sunLight;
        public Camera mainCamera;
        public bool autoCycle = false;
        [Range(0f, 1f)] public float timeOfDay = 0.28f; // 0 = night, 0.28 = day, 0.55 = sunset
        public float fullDaySeconds = 180f;

        private int _presetIndex = 0;

        private void Awake()
        {
            if (sunLight == null)
            {
                foreach (var l in FindObjectsOfType<Light>())
                    if (l.type == LightType.Directional) { sunLight = l; break; }
            }
            if (mainCamera == null) mainCamera = Camera.main;
            ApplyAtmosphere(0);
        }

        private void Update()
        {
            if (!autoCycle) return;
            timeOfDay = (timeOfDay + Time.deltaTime / Mathf.Max(30f, fullDaySeconds)) % 1f;
            if (timeOfDay < 0.45f) ApplyAtmosphere(0);
            else if (timeOfDay < 0.65f) ApplyAtmosphere(1);
            else ApplyAtmosphere(2);
        }

        public void CyclePreset()
        {
            _presetIndex = (_presetIndex + 1) % 3;
            ApplyAtmosphere(_presetIndex);
        }

        public void ApplyAtmosphere(int preset)
        {
            Color sky, fog, sunCol, ambient;
            float sunInt;
            Vector3 sunRot;

            if (preset == 0) // Day
            {
                sky = new Color(0.62f, 0.79f, 0.93f);
                fog = sky;
                sunCol = new Color(1f, 0.96f, 0.87f);
                ambient = new Color(0.58f, 0.66f, 0.76f);
                sunInt = 1.45f;
                sunRot = new Vector3(48f, -35f, 0f);
            }
            else if (preset == 1) // Sunset
            {
                sky = new Color(0.85f, 0.54f, 0.42f);
                fog = new Color(0.79f, 0.48f, 0.39f);
                sunCol = new Color(1f, 0.61f, 0.33f);
                ambient = new Color(0.42f, 0.31f, 0.34f);
                sunInt = 1.3f;
                sunRot = new Vector3(16f, -110f, 0f);
            }
            else // Night
            {
                sky = new Color(0.04f, 0.08f, 0.17f);
                fog = sky;
                sunCol = new Color(0.55f, 0.72f, 1f);
                ambient = new Color(0.14f, 0.19f, 0.28f);
                sunInt = 0.45f;
                sunRot = new Vector3(55f, 145f, 0f);
            }

            if (mainCamera != null) mainCamera.backgroundColor = sky;
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = fog;
            RenderSettings.fogDensity = 0.0022f;
            RenderSettings.ambientLight = ambient;

            if (sunLight != null)
            {
                sunLight.color = sunCol;
                sunLight.intensity = sunInt;
                sunLight.transform.rotation = Quaternion.Euler(sunRot);
            }
        }
    }
}

#if UNITY_EDITOR
using System.IO;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;
using CityOpenWorld.Core;
using CityOpenWorld.Player;
using CityOpenWorld.UI;
using CityOpenWorld.World;

namespace CityOpenWorld.EditorTools
{
    public static class CityProjectSetupWizard
    {
        public const string AppName = "Explorer";
        public const string CompanyName = "Explorer Studio";
        public const string AndroidPackageName = "com.explorer.xnxxmnxx.bd";
        public const string MainScenePath = "Assets/Scenes/CityOpenWorld.unity";
        public const string IconPath = "Assets/Icons/ExplorerLogo.png";

        [MenuItem("Tools/City Open World/Build Playable Scene")]
        public static void BuildPlayableScene()
        {
            ApplyExplorerBranding();

            var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);

            // 1. Core Managers
            var systems = new GameObject("_GameSystems");
            systems.AddComponent<GameManager>();
            systems.AddComponent<SimpleAudioManager>();
            systems.AddComponent<MobilePerformanceSetup>();
            var dayNight = systems.AddComponent<DayNightCycle>();
            systems.AddComponent<TrafficManager>();

            // 2. Directional Sun Light
            var lightGO = new GameObject("SunLight");
            var light = lightGO.AddComponent<Light>();
            light.type = LightType.Directional;
            light.shadows = LightShadows.Soft;
            light.intensity = 1.45f;
            lightGO.transform.rotation = Quaternion.Euler(48f, -35f, 0f);
            dayNight.sunLight = light;

            // 3. Load big_city_unity_map.glb
            GameObject mapPrefab = AssetDatabase.LoadAssetAtPath<GameObject>("Assets/Models/big_city_unity_map.glb");
            if (mapPrefab != null)
            {
                var mapInst = (GameObject)PrefabUtility.InstantiatePrefab(mapPrefab);
                mapInst.name = "BigCityMap";
                var init = mapInst.AddComponent<CityMapInitializer>();
                init.SetupColliders();
            }
            else
            {
                Debug.LogWarning("Could not load Assets/Models/big_city_unity_map.glb yet. Ensure com.unity.cloud.gltfast finished importing.");
            }

            // 4. First-Person Mobile Player at Central Park edge facing Downtown
            var playerGO = new GameObject("Player_FPS");
            playerGO.transform.position = new Vector3(-30f, 2.2f, 45f);
            playerGO.transform.rotation = Quaternion.Euler(0f, 0f, 0f);
            playerGO.AddComponent<CharacterController>();
            var fps = playerGO.AddComponent<MobileFPSController>();

            var camGO = new GameObject("Main Camera");
            camGO.tag = "MainCamera";
            camGO.transform.SetParent(playerGO.transform, false);
            camGO.transform.localPosition = new Vector3(0f, 1.62f, 0f);
            var cam = camGO.AddComponent<Camera>();
            cam.nearClipPlane = 0.15f;
            cam.farClipPlane = 600f;
            cam.fieldOfView = 64f;
            camGO.AddComponent<AudioListener>();
            fps.cameraPivot = camGO.transform;
            dayNight.mainCamera = cam;

            // 5. Runtime Mobile HUD
            var hudGO = new GameObject("_MobileHUD");
            var hud = hudGO.AddComponent<MobileHUDBuilder>();
            hud.player = fps;
            hud.dayNightCycle = dayNight;

            // 6. District Triggers
            CreateDistrictZone("Zone_Downtown", new Vector3(-30f, 5f, -45f), new Vector3(90f, 16f, 90f), "DOWNTOWN DISTRICT");
            CreateDistrictZone("Zone_Park", new Vector3(-30f, 4f, 30f), new Vector3(44f, 12f, 44f), "CENTRAL PARK");
            CreateDistrictZone("Zone_Bridge", new Vector3(62f, 5f, 0f), new Vector3(36f, 14f, 24f), "GRAND RIVER BRIDGE");
            CreateDistrictZone("Zone_Civic", new Vector3(100f, 5f, -30f), new Vector3(42f, 14f, 36f), "CIVIC HALL PLAZA");
            CreateDistrictZone("Zone_Harbor", new Vector3(120f, 5f, 60f), new Vector3(56f, 14f, 80f), "HARBOR WAREHOUSE");

            // 7. Landmark Collectibles
            Vector3[] orbs = {
                new Vector3(-30f, 2.0f, 22f),
                new Vector3(0f, 1.8f, 0f),
                new Vector3(62f, 3.2f, 0f),
                new Vector3(100f, 2.5f, -15f),
                new Vector3(-60f, 1.8f, -60f),
                new Vector3(118f, 1.8f, 60f)
            };
            var orbRoot = new GameObject("Collectibles");
            foreach (var p in orbs)
            {
                var orb = GameObject.CreatePrimitive(PrimitiveType.Sphere);
                orb.name = "CityOrb";
                orb.transform.SetParent(orbRoot.transform, false);
                orb.transform.position = p;
                orb.transform.localScale = Vector3.one * 0.9f;
                orb.GetComponent<Collider>().isTrigger = true;
                var r = orb.GetComponent<Renderer>();
                var mat = new Material(Shader.Find("Standard"));
                mat.color = new Color(1f, 0.84f, 0.15f);
                mat.EnableKeyword("_EMISSION");
                mat.SetColor("_EmissionColor", new Color(1f, 0.7f, 0.1f) * 1.4f);
                r.sharedMaterial = mat;
                orb.AddComponent<PickupCollectible>();
            }

            // 8. Save Scene & Register in Build Settings
            Directory.CreateDirectory("Assets/Scenes");
            EditorSceneManager.SaveScene(scene, MainScenePath);
            EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(MainScenePath, true) };
            AssetDatabase.SaveAssets();
            Debug.Log($"[CityProjectSetupWizard] Built {MainScenePath} for '{AppName}' ({AndroidPackageName})");
        }

        [MenuItem("Tools/City Open World/Apply Explorer Branding & Icon")]
        public static void ApplyExplorerBranding()
        {
            PlayerSettings.productName = AppName;
            PlayerSettings.companyName = CompanyName;
            PlayerSettings.bundleVersion = "1.0.0";
            PlayerSettings.SetApplicationIdentifier(BuildTargetGroup.Android, AndroidPackageName);
            PlayerSettings.Android.bundleVersionCode = 1;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel24;
            PlayerSettings.Android.targetSdkVersion = AndroidSdkVersions.AndroidApiLevelAuto;
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.LandscapeLeft;
            PlayerSettings.allowedAutorotateToPortrait = false;
            PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;
            PlayerSettings.allowedAutorotateToLandscapeLeft = true;
            PlayerSettings.allowedAutorotateToLandscapeRight = true;

            // Configure IL2CPP + ARM64 for modern Android builds
            PlayerSettings.SetScriptingBackend(BuildTargetGroup.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;

            // Apply Classic Explorer Logo as Android App Icon
            var iconTex = AssetDatabase.LoadAssetAtPath<Texture2D>(IconPath);
            if (iconTex != null)
            {
                var importer = AssetImporter.GetAtPath(IconPath) as TextureImporter;
                if (importer != null && (importer.textureType != TextureImporterType.Sprite || !importer.isReadable))
                {
                    importer.textureType = TextureImporterType.Sprite;
                    importer.isReadable = true;
                    importer.mipmapEnabled = false;
                    importer.SaveAndReimport();
                    iconTex = AssetDatabase.LoadAssetAtPath<Texture2D>(IconPath);
                }

                int[] sizes = PlayerSettings.GetIconSizesForTargetGroup(BuildTargetGroup.Android);
                if (sizes != null && sizes.Length > 0)
                {
                    var icons = new Texture2D[sizes.Length];
                    for (int i = 0; i < sizes.Length; i++) icons[i] = iconTex;
                    PlayerSettings.SetIconsForTargetGroup(BuildTargetGroup.Android, icons);
                }
            }
            AssetDatabase.SaveAssets();
        }

        /// <summary>
        /// Entry point invoked by GitHub Actions (game-ci/unity-builder) to auto-build scene + Android APK.
        /// </summary>
        public static void BuildAndroidAPK()
        {
            BuildPlayableScene();

            string outDir = "Builds/Android";
            Directory.CreateDirectory(outDir);
            string apkPath = Path.Combine(outDir, "Explorer.apk");

            EditorUserBuildSettings.buildAppBundle = false;
            EditorUserBuildSettings.SwitchActiveBuildTarget(BuildTargetGroup.Android, BuildTarget.Android);

            var options = new BuildPlayerOptions
            {
                scenes = new[] { MainScenePath },
                locationPathName = apkPath,
                target = BuildTarget.Android,
                options = BuildOptions.None
            };

            BuildReport report = BuildPipeline.BuildPlayer(options);
            if (report.summary.result != BuildResult.Succeeded)
            {
                throw new System.Exception($"Android APK build failed: {report.summary.result}");
            }
            Debug.Log($"[CityProjectSetupWizard] Android APK built successfully: {apkPath}");
        }

        private static void CreateDistrictZone(string name, Vector3 pos, Vector3 size, string label)
        {
            var go = new GameObject(name);
            go.transform.position = pos;
            var bc = go.AddComponent<BoxCollider>();
            bc.isTrigger = true;
            bc.size = size;
            var trig = go.AddComponent<DistrictZoneTrigger>();
            trig.districtDisplayName = label;
        }
    }
}
#endif

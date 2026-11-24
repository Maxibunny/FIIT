#if UNITY_EDITOR
using System;
using System.Collections.Generic;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.SceneManagement;
using UnityEngine.XR.Interaction.Toolkit.Interactables;

namespace VRLab02.Editor
{
    /// <summary>
    /// Генерирует ГОТОВУЮ сцену лабораторной из стандартных примитивов Unity.
    /// Самый важный объект — оригинальный prefab "Complete XR Origin Set Up Variant" от Unity:
    /// там уже находится XR Origin, контроллеры, Input Actions и локомоция.
    /// Так мы не копируем весь тяжёлый проект и не ломаем его XR-настройки.
    /// </summary>
    public static class VRLab02SceneBuilder
    {
        private const string Root = "Assets/VRLab02";
        private const string MaterialsDirectory = Root + "/GeneratedMaterials";
        private const string SceneDirectory = Root + "/Scenes";
        private const string ScenePath = SceneDirectory + "/VRLab02_EnergyLab.unity";

        [MenuItem("VR Lab 02/1. Build or Rebuild Energy Lab Scene")]
        public static void BuildScene()
        {
            // Не создавать заведомо нерабочую XR-сцену без оригинального рига.
            GameObject rigPrefab = FindCompleteSetupPrefab();
            if (rigPrefab == null)
            {
                EditorUtility.DisplayDialog("VR Lab 02: missing XR rig",
                    "Не найден prefab Complete XR Origin Set Up Variant в Assets/XRI_Examples. " +
                    "Откройте исходный проект XR-Interaction-Toolkit-Examples версии 3.4.0, " +
                    "а затем добавьте папку Assets/VRLab02 из архива.", "OK");
                Debug.LogError("[VR Lab 02] Can't find the official 'Complete XR Origin Set Up Variant' prefab.");
                return;
            }

            if (!EditorSceneManager.SaveCurrentModifiedScenesIfUserWantsTo())
                return;

            EnsureFolder(Root);
            EnsureFolder(MaterialsDirectory);
            EnsureFolder(SceneDirectory);

            Material floor = MakeMaterial("Floor", new Color(0.075f, 0.11f, 0.17f), 0.0f);
            Material platform = MakeMaterial("Platform", new Color(0.12f, 0.19f, 0.27f), 0.0f);
            Material dark = MakeMaterial("Walls", new Color(0.035f, 0.053f, 0.085f), 0.0f);
            Material neonBlue = MakeMaterial("Neon_Cyan", new Color(0.10f, 0.72f, 0.93f), 2.5f);
            Material neonPink = MakeMaterial("Neon_Pink", new Color(0.98f, 0.18f, 0.58f), 2.5f);
            Material neonGold = MakeMaterial("Neon_Amber", new Color(1f, 0.60f, 0.12f), 2.5f);
            Material neonViolet = MakeMaterial("Neon_Violet", new Color(0.53f, 0.27f, 0.95f), 2.5f);
            Material targetHit = MakeMaterial("Target_Hit", new Color(0.30f, 1.0f, 0.36f), 3f);
            Material[] crystalPalette = { neonBlue, neonPink, neonGold, neonViolet };

            Scene scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
            scene.name = "VRLab02_EnergyLab";

            // Официальный prefab гарантирует штатный Input Actions/Interactor stack.
            GameObject xrRig = (GameObject)PrefabUtility.InstantiatePrefab(rigPrefab);
            xrRig.name = "OFFICIAL XRI - Complete XR Origin Set Up Variant (XR Origin + Controllers)";
            xrRig.transform.SetPositionAndRotation(Vector3.zero, Quaternion.identity);

            RenderSettings.skybox = null;
            RenderSettings.ambientMode = AmbientMode.Flat;
            RenderSettings.ambientLight = new Color(0.27f, 0.34f, 0.44f);
            RenderSettings.fog = true;
            RenderSettings.fogColor = new Color(0.025f, 0.042f, 0.08f);
            RenderSettings.fogDensity = 0.022f;

            GameObject room = new GameObject("01 - Room and stage");
            Primitive(PrimitiveType.Cube, "Floor [collider]", room.transform, new Vector3(0, -0.15f, 2f),
                new Vector3(10f, 0.30f, 12f), floor);
            Primitive(PrimitiveType.Cube, "Back wall", room.transform, new Vector3(0, 2.2f, 7.7f),
                new Vector3(10f, 4.6f, .22f), dark);
            Primitive(PrimitiveType.Cube, "Side wall L", room.transform, new Vector3(-5f, 2.2f, 2f),
                new Vector3(.22f, 4.6f, 12f), dark);
            Primitive(PrimitiveType.Cube, "Side wall R", room.transform, new Vector3(5f, 2.2f, 2f),
                new Vector3(.22f, 4.6f, 12f), dark);
            Primitive(PrimitiveType.Cube, "Display pedestal", room.transform, new Vector3(0, .64f, 1.90f),
                new Vector3(1.25f, 1.28f, .90f), platform);
            Primitive(PrimitiveType.Cube, "Pedestal luminous stripe", room.transform,
                new Vector3(0, 1.29f, 1.90f), new Vector3(1.34f, .04f, 1f), neonBlue);
            for (int i = -4; i <= 4; i++)
            {
                Primitive(PrimitiveType.Cube, "Floor grid X " + i, room.transform,
                    new Vector3(i, .008f, 2f), new Vector3(.017f, .012f, 10f), neonBlue, false);
            }
            for (int i = -3; i <= 7; i++)
            {
                Primitive(PrimitiveType.Cube, "Floor grid Z " + i, room.transform,
                    new Vector3(0, .008f, i), new Vector3(9f, .012f, .017f), neonBlue, false);
            }
            Primitive(PrimitiveType.Cube, "Ceiling neon", room.transform, new Vector3(0, 3.5f, 3),
                new Vector3(3f, .06f, .08f), neonPink, false);

            GameObject labelRoot = new GameObject("02 - Instructions and status");
            AddText(labelRoot.transform, "VR ENERGY LAB", new Vector3(0, 2.7f, 4.65f), .12f,
                new Color(.62f, .95f, 1f));
            AddText(labelRoot.transform, "GRIP: PICK UP  |  TRIGGER: ACTIVATE + FIRE", new Vector3(0, 2.38f, 4.65f), .059f,
                Color.white);
            AddText(labelRoot.transform, "EDITOR TEST: SPACE / H = STATUS", new Vector3(0, 2.17f, 4.65f), .050f,
                new Color(.88f, .83f, 1f));
            TextMesh score = AddText(labelRoot.transform, "HITS: 0", new Vector3(0, 1.95f, 4.65f), .10f,
                new Color(.45f, 1f, .57f));
            AddText(labelRoot.transform, "ENERGY CORE", new Vector3(0, .29f, 1.32f), .067f,
                new Color(.6f, .9f, 1f));

            // Цель: обычный Collider принимает попадания от Rigidbody-снарядов.
            GameObject targetObject = Primitive(PrimitiveType.Sphere, "03 - Physics target", null,
                new Vector3(0, 1.38f, 4.4f), Vector3.one * .72f, neonPink);
            VRTarget target = targetObject.AddComponent<VRTarget>();
            target.Configure(targetObject.GetComponent<Renderer>(), neonPink, targetHit, score);
            Primitive(PrimitiveType.Cylinder, "Target stand", room.transform,
                new Vector3(0, .53f, 4.4f), new Vector3(.08f, .55f, .08f), platform);
            Primitive(PrimitiveType.Cube, "Target base", room.transform,
                new Vector3(0, .06f, 4.4f), new Vector3(.9f, .12f, .9f), platform);

            // Корень — физический объект с XR Grab Interactable и Collider.
            GameObject core = new GameObject("04 - ENERGY CORE [XR Grab + Activate]");
            core.transform.position = new Vector3(0, 1.62f, 1.9f);
            SphereCollider coreCollider = core.AddComponent<SphereCollider>();
            coreCollider.radius = 0.25f;
            Rigidbody rigidbody = core.AddComponent<Rigidbody>();
            rigidbody.mass = 0.5f;
            rigidbody.useGravity = false; // Кристалл парит над пьедесталом.
            rigidbody.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;
            XRGrabInteractable grab = core.AddComponent<XRGrabInteractable>();
            grab.throwOnDetach = false;

            // Отдельная визуальная оболочка позволяет анимировать масштаб,
            // не изменяя Rigidbody, XR Grab и реальный размер коллайдера.
            GameObject visual = new GameObject("Animated visual (rotate and pulse)");
            visual.transform.SetParent(core.transform, false);
            GameObject crystal = Primitive(PrimitiveType.Sphere, "Crystal mesh / material changes",
                visual.transform, Vector3.zero, Vector3.one * 0.44f, neonBlue, false);
            Primitive(PrimitiveType.Cube, "Crystal facet", visual.transform,
                Vector3.zero, new Vector3(.31f, .31f, .31f), neonViolet, false).transform.localRotation =
                Quaternion.Euler(25, 45, 25);
            GameObject halo1 = Primitive(PrimitiveType.Cylinder, "Rotating halo 1", visual.transform,
                Vector3.zero, new Vector3(.39f, .016f, .39f), neonBlue, false);
            halo1.transform.localRotation = Quaternion.Euler(30, 0, 25);
            GameObject halo2 = Primitive(PrimitiveType.Cylinder, "Rotating halo 2", visual.transform,
                Vector3.zero, new Vector3(.38f, .012f, .38f), neonPink, false);
            halo2.transform.localRotation = Quaternion.Euler(67, 0, -25);

            GameObject muzzle = new GameObject("Projectile muzzle +forward");
            muzzle.transform.SetParent(core.transform, false);
            muzzle.transform.localPosition = new Vector3(0, 0, 0.38f);
            muzzle.transform.localRotation = Quaternion.identity;
            AudioSource sound = core.AddComponent<AudioSource>();
            sound.playOnAwake = false;
            sound.spatialBlend = 1f;
            VREnergyCore behavior = core.AddComponent<VREnergyCore>();
            behavior.Configure(crystal.GetComponent<Renderer>(), visual.transform, muzzle.transform,
                crystalPalette, neonGold, target);

            // Освещение комнаты.
            GameObject directional = new GameObject("05 - Directional light");
            Light sun = directional.AddComponent<Light>();
            sun.type = LightType.Directional;
            sun.color = new Color(.69f, .81f, 1f);
            sun.intensity = .7f;
            directional.transform.rotation = Quaternion.Euler(48f, -20f, 0f);
            GameObject point = new GameObject("Pedestal point light");
            point.transform.position = new Vector3(0, 2.08f, 1.9f);
            Light glow = point.AddComponent<Light>();
            glow.type = LightType.Point;
            glow.color = new Color(.1f, .75f, 1f);
            glow.range = 3.8f;
            glow.intensity = 3f;

            new GameObject("06 - Runtime diagnostics").AddComponent<VRLabDiagnostics>();
            EditorSceneManager.MarkSceneDirty(scene);
            EditorSceneManager.SaveScene(scene, ScenePath);
            PutSceneFirstInBuildSettings();
            AssetDatabase.SaveAssets();
            AssetDatabase.Refresh();
            Debug.Log("[VR Lab 02] Scene created: " + ScenePath);
            ValidateScene();
            EditorUtility.DisplayDialog("VR Lab 02", "Сцена создана!\n" + ScenePath +
                "\n\nGrip — захват, Trigger — активация.\nВ редакторе Space — тест.", "OK");
        }

        [MenuItem("VR Lab 02/2. Validate Open Scene")]
        public static void ValidateScene()
        {
            VREnergyCore core = UnityEngine.Object.FindFirstObjectByType<VREnergyCore>();
            VRTarget target = UnityEngine.Object.FindFirstObjectByType<VRTarget>();
            XRGrabInteractable grab = UnityEngine.Object.FindFirstObjectByType<XRGrabInteractable>();
            bool rigPresent = GameObject.Find("OFFICIAL XRI - Complete XR Origin Set Up Variant (XR Origin + Controllers)") != null;
            bool good = core != null && target != null && grab != null && rigPresent &&
                core.GetComponent<Rigidbody>() != null && core.GetComponent<AudioSource>() != null;
            if (good)
                Debug.Log("[VR Lab 02] PASS: XR rig, XR Grab Interactable, Energy Core, Rigidbody, AudioSource and Target found.");
            else
                Debug.LogError("[VR Lab 02] FAIL: Missing components. Run '1. Build or Rebuild Energy Lab Scene' again.");
        }

        private static GameObject FindCompleteSetupPrefab()
        {
            // Проверено по дереву файлов репозитория XRI Examples 3.4.0:
            // prefab лежит в Global/Prefabs, а не называется буквально "Complete Set Up".
            const string exactPath =
                "Assets/XRI_Examples/Global/Prefabs/Complete XR Origin Set Up Variant.prefab";
            GameObject exact = AssetDatabase.LoadAssetAtPath<GameObject>(exactPath);
            if (exact != null) return exact;

            // Дополнительные варианты расположения в других версиях/установках.
            // Официальный Starter Assets sample тоже может содержать XR Origin.
            string[] roots = { "Assets/XRI_Examples", "Assets/Samples" };
            string[] guids = AssetDatabase.FindAssets("t:Prefab", roots);
            foreach (string guid in guids)
            {
                string path = AssetDatabase.GUIDToAssetPath(guid);
                string name = System.IO.Path.GetFileNameWithoutExtension(path).Replace("_", " ");
                if (name.Equals("Complete XR Origin Set Up Variant", StringComparison.OrdinalIgnoreCase))
                    return AssetDatabase.LoadAssetAtPath<GameObject>(path);
            }
            foreach (string guid in guids)
            {
                string path = AssetDatabase.GUIDToAssetPath(guid);
                string name = System.IO.Path.GetFileNameWithoutExtension(path).Replace("_", " ");
                if (name.StartsWith("Complete XR Origin Set Up", StringComparison.OrdinalIgnoreCase) ||
                    name.Equals("Complete Set Up", StringComparison.OrdinalIgnoreCase))
                    return AssetDatabase.LoadAssetAtPath<GameObject>(path);
            }
            return null;
        }

        private static void EnsureFolder(string folder)
        {
            if (AssetDatabase.IsValidFolder(folder)) return;
            string parent = System.IO.Path.GetDirectoryName(folder).Replace('\\', '/');
            EnsureFolder(parent);
            AssetDatabase.CreateFolder(parent, System.IO.Path.GetFileName(folder));
        }

        private static Material MakeMaterial(string name, Color baseColor, float emission)
        {
            string path = MaterialsDirectory + "/" + name + ".mat";
            Material material = AssetDatabase.LoadAssetAtPath<Material>(path);
            if (material == null)
            {
                Shader shader = Shader.Find("Universal Render Pipeline/Lit");
                if (shader == null) shader = Shader.Find("Standard");
                if (shader == null) throw new InvalidOperationException("URP/Lit or Standard shader not found");
                material = new Material(shader);
                AssetDatabase.CreateAsset(material, path);
            }
            if (material.HasProperty("_BaseColor")) material.SetColor("_BaseColor", baseColor);
            if (material.HasProperty("_Color")) material.SetColor("_Color", baseColor);
            if (material.HasProperty("_EmissionColor"))
            {
                material.EnableKeyword("_EMISSION");
                material.SetColor("_EmissionColor", baseColor * emission);
            }
            EditorUtility.SetDirty(material);
            return material;
        }

        private static GameObject Primitive(PrimitiveType type, string name, Transform parent,
            Vector3 position, Vector3 scale, Material material, bool keepCollider = true)
        {
            GameObject item = GameObject.CreatePrimitive(type);
            item.name = name;
            if (parent != null) item.transform.SetParent(parent, false);
            item.transform.localPosition = position;
            item.transform.localScale = scale;
            Renderer renderer = item.GetComponent<Renderer>();
            if (renderer != null) renderer.sharedMaterial = material;
            if (!keepCollider)
            {
                Collider collider = item.GetComponent<Collider>();
                if (collider != null) UnityEngine.Object.DestroyImmediate(collider);
            }
            return item;
        }

        private static TextMesh AddText(Transform parent, string text, Vector3 position,
            float characterSize, Color color)
        {
            GameObject go = new GameObject("Label: " + text);
            go.transform.SetParent(parent, false);
            go.transform.localPosition = position;
            TextMesh mesh = go.AddComponent<TextMesh>();
            mesh.text = text;
            mesh.fontSize = 64;
            mesh.characterSize = characterSize;
            mesh.anchor = TextAnchor.MiddleCenter;
            mesh.alignment = TextAlignment.Center;
            mesh.color = color;
            return mesh;
        }

        private static void PutSceneFirstInBuildSettings()
        {
            List<EditorBuildSettingsScene> scenes = new List<EditorBuildSettingsScene>();
            scenes.Add(new EditorBuildSettingsScene(ScenePath, true));
            foreach (EditorBuildSettingsScene previous in EditorBuildSettings.scenes)
            {
                if (!string.Equals(previous.path, ScenePath, StringComparison.OrdinalIgnoreCase))
                    scenes.Add(previous);
            }
            EditorBuildSettings.scenes = scenes.ToArray();
        }
    }
}
#endif

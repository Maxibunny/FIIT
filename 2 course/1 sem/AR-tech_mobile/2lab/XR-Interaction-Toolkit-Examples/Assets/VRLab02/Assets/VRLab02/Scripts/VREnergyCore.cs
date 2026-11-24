using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.XR.Interaction.Toolkit;
using UnityEngine.XR.Interaction.Toolkit.Interactables;

namespace VRLab02
{
    /// <summary>
    /// Главный учебный объект. XR Grab Interactable реагирует на Grip (захват)
    /// и Activate / Trigger (использование уже захваченного объекта).
    /// При активации: смена материала, звуковой сигнал, анимация и AddForce.
    /// </summary>
    [RequireComponent(typeof(XRGrabInteractable), typeof(Rigidbody), typeof(AudioSource))]
    public sealed class VREnergyCore : MonoBehaviour
    {
        [Header("Ссылки на объекты, назначаются построителем сцены")]
        [SerializeField] private Renderer crystalRenderer;
        [SerializeField] private Transform animatedVisual;
        [SerializeField] private Transform muzzle;
        [SerializeField] private Material[] crystalMaterials;
        [SerializeField] private Material projectileMaterial;
        [SerializeField] private VRTarget target;

        [Header("Параметры действия")]
        [SerializeField, Min(0.2f)] private float shotImpulse = 1.2f;
        [SerializeField, Min(0.1f)] private float cooldownSeconds = 0.35f;
        [SerializeField, Min(0.1f)] private float projectileLifetime = 8f;

        private XRGrabInteractable grab;
        private AudioSource audioSource;
        private Vector3 visualBaseScale;
        private int colorIndex;
        private float nextAllowedActivation;
        private float pulseEndsAt;
        private AudioClip tone;
        private bool activatedOnce;

        public int Activations { get; private set; }
        public bool WasActivated => activatedOnce;

        /// <summary>Ссылки передаются в Editor при генерации сцены.</summary>
        public void Configure(Renderer rendererReference, Transform visual, Transform shootPoint,
            Material[] palette, Material ballMaterial, VRTarget scoreTarget)
        {
            crystalRenderer = rendererReference;
            animatedVisual = visual;
            muzzle = shootPoint;
            crystalMaterials = palette;
            projectileMaterial = ballMaterial;
            target = scoreTarget;
        }

        private void Awake()
        {
            grab = GetComponent<XRGrabInteractable>();
            audioSource = GetComponent<AudioSource>();
            visualBaseScale = animatedVisual != null ? animatedVisual.localScale : Vector3.one;
            audioSource.playOnAwake = false;
            audioSource.spatialBlend = 1f; // 3D-звук: громче рядом с кристаллом.
            audioSource.minDistance = 0.7f;
            audioSource.maxDistance = 10f;
            tone = CreateTone(); // Звук генерируется в памяти, WAV скачивать не нужно.
            audioSource.clip = tone;
            RefreshMaterial();
        }

        private void OnEnable()
        {
            if (grab == null) grab = GetComponent<XRGrabInteractable>();
            // XRI вызывает это событие при Trigger, пока объект удерживается.
            grab.activated.AddListener(OnXRActivated);
        }

        private void OnDisable()
        {
            if (grab != null) grab.activated.RemoveListener(OnXRActivated);
        }

        private void OnDestroy()
        {
            if (tone != null) Destroy(tone);
        }

        private void OnXRActivated(ActivateEventArgs args)
        {
            Activate();
        }

        private void Update()
        {
#if UNITY_EDITOR
            // Только для предварительного теста: Space имитирует действие Trigger.
            // Для защиты нужно показать событие от настоящего XR-контроллера.
            if (Keyboard.current != null && Keyboard.current.spaceKey.wasPressedThisFrame)
                Activate();
#endif
            if (animatedVisual == null) return;

            // Постоянное медленное вращение декоративной оболочки.
            animatedVisual.Rotate(Vector3.up, 24f * Time.deltaTime, Space.Self);

            // Кодовая анимация импульса после активации.
            float remaining = Mathf.Max(0f, pulseEndsAt - Time.time);
            float normalized = Mathf.Clamp01(remaining / 0.42f);
            float pulse = 1f + 0.28f * normalized * Mathf.Abs(Mathf.Sin(20f * Time.time));
            animatedVisual.localScale = visualBaseScale * pulse;
        }

        /// <summary>
        /// Можно вызвать из UnityEvent или тестового меню. Ограничение частоты
        /// препятствует созданию десятков шаров при удержании Trigger.
        /// </summary>
        public void Activate()
        {
            if (Time.time < nextAllowedActivation) return;
            nextAllowedActivation = Time.time + cooldownSeconds;
            activatedOnce = true;
            Activations++;

            // 1. Изменение материала (а не просто запись числа в переменную).
            if (crystalMaterials != null && crystalMaterials.Length != 0)
                colorIndex = (colorIndex + 1) % crystalMaterials.Length;
            RefreshMaterial();

            // 2. Звук.
            if (audioSource != null) audioSource.Play();

            // 3. Анимация.
            pulseEndsAt = Time.time + 0.42f;

            // 4. Физика: выстрелить Rigidbody-сферой с помощью AddForce.
            FirePhysicsProjectile();
            Debug.Log($"[VR Lab 02] Активация #{Activations}: материал + звук + анимация + физическая сила");
        }

        private void RefreshMaterial()
        {
            if (crystalRenderer == null || crystalMaterials == null || crystalMaterials.Length == 0)
                return;
            if (crystalMaterials[colorIndex] != null)
                crystalRenderer.sharedMaterial = crystalMaterials[colorIndex];
        }

        private void FirePhysicsProjectile()
        {
            Transform origin = muzzle != null ? muzzle : transform;
            Vector3 direction = origin.forward.normalized;
            Vector3 spawnPosition = origin.position + direction * 0.26f;

            GameObject ball = GameObject.CreatePrimitive(PrimitiveType.Sphere);
            ball.name = "Physics projectile / Rigidbody.AddForce";
            ball.transform.SetPositionAndRotation(spawnPosition, Quaternion.identity);
            ball.transform.localScale = Vector3.one * 0.13f;
            if (projectileMaterial != null)
                ball.GetComponent<Renderer>().sharedMaterial = projectileMaterial;

            Rigidbody body = ball.AddComponent<Rigidbody>();
            body.mass = 0.12f;
            body.useGravity = true;
            body.collisionDetectionMode = CollisionDetectionMode.ContinuousDynamic;
            // ForceMode.Impulse: мгновенное изменение импульса, физическое движение.
            body.AddForce(direction * shotImpulse, ForceMode.Impulse);
            ball.AddComponent<VRProjectile>();
            Destroy(ball, projectileLifetime);
        }

        private static AudioClip CreateTone()
        {
            // Два синусоидальных тона + плавное затухание; генерация без импортируемого аудио.
            const int hz = 44100;
            const float duration = 0.22f;
            int length = Mathf.RoundToInt(hz * duration);
            float[] samples = new float[length];
            for (int i = 0; i < length; i++)
            {
                float t = i / (float)hz;
                float envelope = Mathf.Pow(1f - i / (float)length, 2f);
                samples[i] = (Mathf.Sin(2f * Mathf.PI * 660f * t) +
                              0.33f * Mathf.Sin(2f * Mathf.PI * 990f * t))
                             * 0.28f * envelope;
            }
            AudioClip clip = AudioClip.Create("EnergyCoreSynthTone", length, 1, hz, false);
            clip.SetData(samples, 0);
            return clip;
        }
    }
}

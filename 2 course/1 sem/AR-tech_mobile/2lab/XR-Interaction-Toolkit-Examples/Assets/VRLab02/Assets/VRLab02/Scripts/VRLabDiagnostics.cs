using UnityEngine;
using UnityEngine.InputSystem;
using UnityEngine.XR;

namespace VRLab02
{
    /// <summary>Небольшая встроенная диагностика запуска, без сторонних библиотек.</summary>
    public sealed class VRLabDiagnostics : MonoBehaviour
    {
        private void Start()
        {
            Debug.Log("[VR Lab 02] Сцена загружена. Grip = взять кристалл; Trigger = активировать; в редакторе Space = тест.");
            Debug.Log("[VR Lab 02] XR устройство активно: " + XRSettings.isDeviceActive);
        }

        private void Update()
        {
#if UNITY_EDITOR
            if (Keyboard.current != null && Keyboard.current.hKey.wasPressedThisFrame)
                PrintStatus();
#endif
        }

        public void PrintStatus()
        {
            var core = FindFirstObjectByType<VREnergyCore>();
            var target = FindFirstObjectByType<VRTarget>();
            Debug.Log($"[VR Lab 02] Активный XR: {XRSettings.isDeviceActive}; активаций: {(core != null ? core.Activations : -1)}; попаданий: {(target != null ? target.Hits : -1)}");
        }
    }
}

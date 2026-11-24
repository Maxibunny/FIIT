using UnityEngine;

namespace VRLab02
{
    /// <summary>
    /// Принимает столкновения снарядов с мишенью, ведёт счёт и меняет её цвет.
    /// Physics работает с обычными Rigidbody и Collider.
    /// </summary>
    [RequireComponent(typeof(Collider))]
    public sealed class VRTarget : MonoBehaviour
    {
        [SerializeField] private Renderer targetRenderer;
        [SerializeField] private Material idleMaterial;
        [SerializeField] private Material hitMaterial;
        [SerializeField] private TextMesh scoreLabel;
        private float highlightUntil;

        public int Hits { get; private set; }

        public void Configure(Renderer rendererReference, Material defaultMaterial,
            Material flashMaterial, TextMesh scoreText)
        {
            targetRenderer = rendererReference;
            idleMaterial = defaultMaterial;
            hitMaterial = flashMaterial;
            scoreLabel = scoreText;
            UpdateScore();
        }

        private void OnCollisionEnter(Collision collision)
        {
            if (collision.gameObject.GetComponent<VRProjectile>() == null) return;
            Hits++;
            highlightUntil = Time.time + 0.24f;
            if (targetRenderer != null && hitMaterial != null)
                targetRenderer.sharedMaterial = hitMaterial;
            UpdateScore();
            Debug.Log($"[VR Lab 02] Попаданий: {Hits}");
            Destroy(collision.gameObject);
        }

        private void Update()
        {
            if (Time.time >= highlightUntil && targetRenderer != null && idleMaterial != null &&
                targetRenderer.sharedMaterial != idleMaterial)
                targetRenderer.sharedMaterial = idleMaterial;
        }

        private void UpdateScore()
        {
            if (scoreLabel != null) scoreLabel.text = "HITS: " + Hits;
        }
    }
}

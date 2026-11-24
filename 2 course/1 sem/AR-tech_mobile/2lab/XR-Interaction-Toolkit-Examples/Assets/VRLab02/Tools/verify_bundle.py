"""Offline integrity check of the package. Does not claim Unity compilation."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
files = {
    'README.md': ['Unity 6000.3', 'XRLab_NONEXISTENT_MARKER'],
    'Assets/VRLab02/Editor/VRLab02SceneBuilder.cs': [
        'BuildScene()', 'FindCompleteSetupPrefab()', 'VRLab02_EnergyLab.unity',
        'XRGrabInteractable', 'PutSceneFirstInBuildSettings()', 'ValidateScene()'],
    'Assets/VRLab02/Scripts/VREnergyCore.cs': [
        'grab.activated.AddListener(OnXRActivated)',
        'crystalRenderer.sharedMaterial', 'audioSource.Play()',
        'animatedVisual.localScale', 'body.AddForce(direction * shotImpulse, ForceMode.Impulse)'],
    'Assets/VRLab02/Scripts/VRTarget.cs': ['OnCollisionEnter', 'Hits++'],
    'Assets/VRLab02/Scripts/VRProjectile.cs': ['class VRProjectile'],
    'Assets/VRLab02/Scripts/VRLabDiagnostics.cs': ['XRSettings.isDeviceActive'],
    'Docs/Чеклист_проверки.md': ['PASS'],
    'Docs/Отчет_к_лабораторной_2.md': ['Результаты'],
    'Tools/Install-Overlay.ps1': ['ProjectPath'],
}
files['README.md'] = ['Unity 6000.3', 'VRLab02_EnergyLab']
for name, expected in files.items():
    file = root / name
    assert file.is_file(), f'Missing {file}'
    content = file.read_text(encoding='utf-8')
    for needle in expected:
        assert needle in content, f'Expected {needle} in {name}'

# Basic checks for balanced braces (ignoring braces in strings is not needed here).
for file in (root / 'Assets/VRLab02').rglob('*.cs'):
    txt = file.read_text(encoding='utf-8')
    assert txt.count('{') == txt.count('}'), f'Unbalanced braces: {file}'
print(f'PASS — {len(files)} key files, required APIs and C# brace counts are present.')
print('NOTICE — This is an offline static test, not Unity compilation or VR runtime testing.')

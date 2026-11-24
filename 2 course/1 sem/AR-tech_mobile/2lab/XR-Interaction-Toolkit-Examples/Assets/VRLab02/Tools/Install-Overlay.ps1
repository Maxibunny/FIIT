# Usage (PowerShell): .\Install-Overlay.ps1 -ProjectPath 'D:\Projects\XR-Interaction-Toolkit-Examples'
# Copies just our Assets/VRLab02 folder. Does not overwrite original Unity examples.
param([Parameter(Mandatory=$true)][string]$ProjectPath)
$ErrorActionPreference = 'Stop'
$source = Join-Path (Split-Path $PSScriptRoot -Parent) 'Assets\VRLab02'
$targetAssets = Join-Path $ProjectPath 'Assets'
if (-not (Test-Path (Join-Path $ProjectPath 'Packages\manifest.json'))) {
    throw "Указан не корень Unity-проекта: $ProjectPath"
}
if (-not (Test-Path (Join-Path $targetAssets 'XRI_Examples'))) {
    throw 'Не найдена папка Assets/XRI_Examples: требуется исходный официальный проект Unity.'
}
Copy-Item -Path $source -Destination $targetAssets -Recurse -Force
Write-Host 'VR Lab 02 installed. Open Unity > VR Lab 02 > 1. Build or Rebuild Energy Lab Scene.'

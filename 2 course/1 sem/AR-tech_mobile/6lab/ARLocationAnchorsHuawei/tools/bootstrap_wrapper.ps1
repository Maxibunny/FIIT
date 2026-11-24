# Bootstraps the OFFICIAL Gradle 8.9 wrapper JAR.
# It cannot be bundled here; downloads are checked against the Gradle official SHA-256.
# The JAR is the only file downloaded by this script. The wrapper then downloads Gradle 8.9.
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$target = Join-Path $projectRoot 'gradle\wrapper\gradle-wrapper.jar'
$expected = '498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17'

if (Test-Path -LiteralPath $target) {
    $existing = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($existing -eq $expected) { exit 0 }
    throw ('Gradle Wrapper JAR already exists but has an unexpected SHA-256: ' + $existing)
}

$parent = Split-Path -Parent $target
New-Item -ItemType Directory -Path $parent -Force | Out-Null
$temp = Join-Path $parent ('gradle-wrapper-' + [guid]::NewGuid().ToString('N') + '.tmp')
$urls = @(
  'https://services.gradle.org/distributions/gradle-8.9-wrapper.jar',
  'https://raw.githubusercontent.com/gradle/gradle/v8.9.0/gradle/wrapper/gradle-wrapper.jar'
)
try {
    foreach ($url in $urls) {
        try {
            Write-Host ('Downloading official Gradle 8.9 Wrapper JAR: ' + $url)
            Invoke-WebRequest -Uri $url -OutFile $temp -UseBasicParsing -TimeoutSec 120
            $actual = (Get-FileHash -LiteralPath $temp -Algorithm SHA256).Hash.ToLowerInvariant()
            if ($actual -ne $expected) {
                Write-Warning ('SHA-256 mismatch; download discarded: ' + $actual)
                Remove-Item -LiteralPath $temp -Force
                continue
            }
            Move-Item -LiteralPath $temp -Destination $target -Force
            Write-Host 'Official Gradle Wrapper JAR verified.'
            exit 0
        } catch {
            Write-Warning ('Download failed from ' + $url + ': ' + $_.Exception.Message)
            if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Force }
        }
    }
    throw 'Cannot download verified Gradle Wrapper JAR. Check internet access to services.gradle.org or raw.githubusercontent.com.'
} finally {
    if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Force }
}

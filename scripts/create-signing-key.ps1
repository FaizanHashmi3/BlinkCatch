# Creates the release signing key for Lanv AI (run once, keep the output folder safe forever).
# Every APK you publish must be signed with this same key, otherwise users can't install updates.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\create-signing-key.ps1
# Needs a JDK (keytool). Set JAVA_HOME or put keytool on PATH.

$ErrorActionPreference = 'Stop'
$outDir = Join-Path $env:USERPROFILE 'LanvAI-signing'
$keystore = Join-Path $outDir 'lanv-release.jks'

if (Test-Path $keystore) {
    Write-Host "A key already exists at $keystore - not overwriting it." -ForegroundColor Yellow
    exit 1
}

$keytool = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\keytool.exe' } else { 'keytool' }
New-Item -ItemType Directory -Force $outDir | Out-Null

$bytes = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$password = [Convert]::ToBase64String($bytes) -replace '[^A-Za-z0-9]', ''
$alias = 'lanvai'

& $keytool -genkeypair -v -keystore $keystore -alias $alias -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass $password -keypass $password -dname "CN=Lanv AI, O=Lanv AI, C=IN" | Out-Null

$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore))
Set-Content -Path (Join-Path $outDir 'LANV_KEYSTORE_BASE64.txt') -Value $base64 -NoNewline
Set-Content -Path (Join-Path $outDir 'SECRETS.txt') -Value @"
Add these 4 secrets in GitHub: repo > Settings > Secrets and variables > Actions > New repository secret

LANV_KEYSTORE_BASE64  = (paste the whole content of LANV_KEYSTORE_BASE64.txt)
LANV_KEYSTORE_PASSWORD = $password
LANV_KEY_ALIAS         = $alias
LANV_KEY_PASSWORD      = $password

BACK UP THIS WHOLE FOLDER (e.g. Google Drive + a USB stick).
If you lose lanv-release.jks or the password, you can never ship an update to existing users.
Never commit this folder to git.
"@

Write-Host "Signing key created in $outDir" -ForegroundColor Green
Write-Host "Open $outDir\SECRETS.txt and follow the steps."

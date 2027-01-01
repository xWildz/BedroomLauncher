# One-time setup: lets GitHub sign the apps with this PC's key, so TV Remote can update itself from GitHub.
# Copies the key to the clipboard and opens the page to paste it in. The key isn't shown, saved or sent anywhere else.
$ks = Join-Path $env:USERPROFILE ".android\debug.keystore"
$page = "https://github.com/xWildz/BedroomLauncher/settings/secrets/actions/new"
$runs = "https://github.com/xWildz/BedroomLauncher/actions/workflows/build.yml"
if (-not (Test-Path -LiteralPath $ks)) { Write-Host "No signing key found at $ks"; exit 1 }
[Convert]::ToBase64String([IO.File]::ReadAllBytes($ks)) | Set-Clipboard
Write-Host ""
Write-Host "The signing key is on the clipboard. A GitHub page is opening in your browser."
Write-Host ""
Write-Host "  1. Name:    ANDROID_DEBUG_KEYSTORE"
Write-Host "  2. Secret:  click in the big box and press Ctrl+V"
Write-Host "  3. Click    Add secret"
Write-Host ""
Write-Host "Don't paste it anywhere else. Anyone with this key could sign a fake update."
Start-Process $page
Read-Host "When GitHub has saved it, press Enter here"
Set-Clipboard -Value " "
Write-Host "Clipboard cleared. Last step: on the page that opens, click Run workflow, then the green Run workflow button."
Start-Process $runs

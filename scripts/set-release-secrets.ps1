# Creates the release signing key (if it does not exist yet) and saves it as the four GitHub secrets the
# release workflow needs (see RELEASING.md). Asks for the password in this window only; it is passed to
# keytool through an environment variable of this process and never written to disk.
param([string]$Keystore = "$HOME\kotlin-go-release.jks", [string]$Alias = 'kotlin-go')
$ErrorActionPreference = 'Stop'

function Read-Password([string]$prompt) {
  $secure = Read-Host $prompt -AsSecureString
  [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
}

try {
  $exists = Test-Path $Keystore
  while ($true) {
    $password = Read-Password ($(if ($exists) { 'Password of the existing keystore' } else { 'New keystore password (6+ characters)' }))
    if ($password.Length -lt 6) { Write-Host 'At least 6 characters, please.' -ForegroundColor Yellow; continue }
    if ($exists -or (Read-Password 'Type it again') -ceq $password) { break }
    Write-Host 'The two did not match. Try again.' -ForegroundColor Yellow
  }
  $env:KOTLINGO_RELEASE_PASSWORD = $password

  if (-not $exists) {
    $keytool = (Get-Command keytool -ErrorAction SilentlyContinue).Source
    if (-not $keytool -and $env:JAVA_HOME) { $keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
    if (-not $keytool -or -not (Test-Path $keytool)) { throw 'keytool not found: install a JDK or set JAVA_HOME.' }
    & $keytool -genkeypair -keystore $Keystore -alias $Alias -keyalg RSA -keysize 4096 -validity 10000 `
      -dname 'CN=The Kotlin Go Authors' -storepass:env KOTLINGO_RELEASE_PASSWORD -keypass:env KOTLINGO_RELEASE_PASSWORD
    if ($LASTEXITCODE) { throw 'keytool could not create the keystore.' }
    Write-Host "Created $Keystore. Back it up: every future release must be signed with it." -ForegroundColor Green
  }

  [Convert]::ToBase64String([IO.File]::ReadAllBytes($Keystore)) | gh secret set RELEASE_KEYSTORE_BASE64
  $Alias | gh secret set RELEASE_KEY_ALIAS
  $password | gh secret set RELEASE_KEYSTORE_PASSWORD
  $password | gh secret set RELEASE_KEY_PASSWORD
  gh secret list
  Write-Host 'Done. You can close this window.' -ForegroundColor Green
} finally {
  Remove-Item Env:KOTLINGO_RELEASE_PASSWORD -ErrorAction SilentlyContinue
  Remove-Variable password -ErrorAction SilentlyContinue
}
Read-Host 'Press Enter to close'

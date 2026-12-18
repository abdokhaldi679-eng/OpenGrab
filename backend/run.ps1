# Lance le backend OpenGrab (FastAPI + yt-dlp) sur le port 8000, accessible depuis le reseau local.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$venvPy = Join-Path $PSScriptRoot ".venv\Scripts\python.exe"
if (-not (Test-Path $venvPy)) {
    $basePy = $null
    $candidates = @(
        (Join-Path $env:LOCALAPPDATA "Programs\Python\Python313\python.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\Python\Python312\python.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\Python\Python311\python.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\Python\Python310\python.exe")
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { $basePy = $candidate; break }
    }
    if (-not $basePy) {
        $cmd = Get-Command python -ErrorAction SilentlyContinue
        if ($cmd -and $cmd.Source -notlike "*WindowsApps*") { $basePy = $cmd.Source }
    }
    if (-not $basePy) {
        $py = Get-Command py -ErrorAction SilentlyContinue
        if ($py) {
            & $py.Source -3 -m venv .venv
        } else {
            throw "Python 3.10+ introuvable. Installez-le depuis python.org puis relancez ce script."
        }
    } else {
        & $basePy -m venv .venv
    }
}

if (-not (Test-Path $venvPy)) { throw "La creation du venv a echoue." }

& $venvPy -m pip install --disable-pip-version-check --quiet --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "Echec de la mise a jour de pip." }
& $venvPy -m pip install --disable-pip-version-check --quiet -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw "Echec de l'installation des dependances." }

Write-Host ""
Write-Host "OpenGrab backend -> http://0.0.0.0:8000 (sante : /health)"
Write-Host "Emulateur : http://10.0.2.2:8000  |  Telephone : http://<IP-LAN-DU-PC>:8000 dans Reglages."
Write-Host ""
& $venvPy -m uvicorn main:app --host 0.0.0.0 --port 8000

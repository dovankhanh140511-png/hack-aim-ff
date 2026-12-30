param(
    [string]$Version = "0.1.0",
    [string]$OutDir  = "dist"
)
$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)

# Chặn nếu còn file dirty
$status = git status --porcelain
if ($status) {
    Write-Host "Có thay đổi chưa commit. Commit hoặc stash trước khi zip:" -ForegroundColor Yellow
    $status
    exit 1
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$zip = Join-Path $OutDir "FFAimAssist-$Version-source.zip"
if (Test-Path $zip) { Remove-Item $zip -Force }

git archive --format=zip --prefix="FFAimAssist-$Version/" HEAD -o $zip

$size = [math]::Round((Get-Item $zip).Length / 1MB, 2)
Write-Host "Created: $zip  ($size MB)" -ForegroundColor Green

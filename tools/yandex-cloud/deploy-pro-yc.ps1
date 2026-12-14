param(
    [Parameter(Mandatory = $true)][string]$TargetCloudId,
    [Parameter(Mandatory = $true)][string]$TargetFolderId,
    [Parameter(Mandatory = $true)][string]$FunctionName,
    [Parameter(Mandatory = $true)][string]$ServiceAccountId,
    [Parameter(Mandatory = $true)][string]$YdbEndpoint,
    [Parameter(Mandatory = $true)][string]$YdbDatabase,
    [string]$YcExecutable,
    [string]$Runtime = "nodejs22",
    [string]$Memory = "256m",
    [string]$ExecutionTimeout = "15s",
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$backendDir = Join-Path $repoRoot "backend-pro-yc"
$zipPath = Join-Path $env:TEMP ("soundo-yc-pkg-" + [guid]::NewGuid().ToString("N") + ".zip")

try {
    if ([string]::IsNullOrWhiteSpace($YcExecutable)) {
        $ycCommand = Get-Command yc -ErrorAction SilentlyContinue
        if ($ycCommand) {
            $YcExecutable = $ycCommand.Source
        } elseif (Test-Path (Join-Path $HOME "yandex-cloud\bin\yc.exe")) {
            $YcExecutable = Join-Path $HOME "yandex-cloud\bin\yc.exe"
        } else {
            throw "yc CLI was not found on PATH or at '$HOME\yandex-cloud\bin\yc.exe'."
        }
    }

    $activeCloud = (& $YcExecutable config get cloud-id).Trim()
    if ($LASTEXITCODE -ne 0 -or $activeCloud -ne $TargetCloudId) {
        throw "Refusing deployment: active yc cloud '$activeCloud' does not match required TargetCloudId '$TargetCloudId'."
    }
    $activeFolder = (& $YcExecutable config get folder-id).Trim()
    if ($LASTEXITCODE -ne 0 -or $activeFolder -ne $TargetFolderId) {
        throw "Refusing deployment: active yc folder '$activeFolder' does not match required TargetFolderId '$TargetFolderId'."
    }

    Push-Location $backendDir
    try {
        & npm run build:function
        if ($LASTEXITCODE -ne 0) { throw "Function bundle build failed." }
    } finally {
        Pop-Location
    }

    $deployDir = Join-Path $backendDir "deploy"
    if (-not (Test-Path (Join-Path $deployDir "index.js")) -or -not (Test-Path (Join-Path $deployDir "package.json"))) {
        throw "Bundled function output is incomplete."
    }

    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::Open($zipPath, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        Get-ChildItem -Path $deployDir -File | ForEach-Object {
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $_.Name, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }

    $sizeBytes = (Get-Item $zipPath).Length
    Write-Output "Target cloud: $TargetCloudId; folder: $TargetFolderId; function: $FunctionName"
    Write-Output "Bundled package size: $sizeBytes bytes"
    if ($sizeBytes -gt 3500000) {
        throw "Package exceeds Yandex Cloud Functions 3.5 MB direct upload limit ($sizeBytes bytes)."
    }
    if ($DryRun) {
        Write-Output "DryRun=true: package validated; skipping function version creation."
        return
    }

    & $YcExecutable serverless function version create `
        --function-name $FunctionName `
        --runtime $Runtime `
        --entrypoint index.handler `
        --memory $Memory `
        --execution-timeout $ExecutionTimeout `
        --service-account-id $ServiceAccountId `
        --source-path $zipPath `
        --environment "YDB_ENDPOINT=$YdbEndpoint,YDB_DATABASE=$YdbDatabase,PAYMENTS_ENABLED=false,YOOKASSA_EXPECT_TEST=true,YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED=true" `
        --format json
    if ($LASTEXITCODE -ne 0) { throw "Yandex Cloud Function version creation failed." }
} finally {
    Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
}

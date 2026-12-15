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
    [string]$LockboxSecretId,
    [string]$LockboxVersionId,
    [switch]$EnableStagingCheckout,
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

    if ($EnableStagingCheckout -and ([string]::IsNullOrWhiteSpace($LockboxSecretId) -or [string]::IsNullOrWhiteSpace($LockboxVersionId))) {
        throw "Staging checkout requires an explicit Lockbox secret and version."
    }

    $stagingEnabled = $EnableStagingCheckout.IsPresent
    $expectedTest = if ($stagingEnabled) { "false" } else { "true" }
    $manualReceiptsConfirmed = if ($stagingEnabled) { "true" } else { "false" }
    $stagingExpiresAt = if ($stagingEnabled) { [DateTimeOffset]::UtcNow.AddDays(7).ToString("o") } else { "" }
    $versionArgs = @(
        "serverless", "function", "version", "create",
        "--function-name", $FunctionName,
        "--runtime", $Runtime,
        "--entrypoint", "index.handler",
        "--memory", $Memory,
        "--execution-timeout", $ExecutionTimeout,
        "--service-account-id", $ServiceAccountId,
        "--source-path", $zipPath,
        "--environment", "YDB_ENDPOINT=$YdbEndpoint,YDB_DATABASE=$YdbDatabase,PAYMENTS_ENABLED=false,STAGING_CHECKOUT_ENABLED=$($stagingEnabled.ToString().ToLowerInvariant()),STAGING_CHECKOUT_EXPIRES_AT=$stagingExpiresAt,YOOKASSA_EXPECT_TEST=$expectedTest,MANUAL_RECEIPTS_CONFIRMED=$manualReceiptsConfirmed,YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED=true"
    )
    if ($LockboxSecretId -or $LockboxVersionId) {
        if ([string]::IsNullOrWhiteSpace($LockboxSecretId) -or [string]::IsNullOrWhiteSpace($LockboxVersionId)) {
            throw "Both LockboxSecretId and LockboxVersionId are required."
        }
        $secretMappings = @(
            @{ Environment = "YOOKASSA_SHOP_ID"; Key = "shop_id" },
            @{ Environment = "YOOKASSA_SECRET_KEY"; Key = "yookassa_secret_key" },
            @{ Environment = "PRO_LICENSE_PRIVATE_KEY_PKCS8"; Key = "pro_license_private_key_pkcs8" },
            @{ Environment = "PRO_LICENSE_KEY_ID"; Key = "pro_license_key_id" },
            @{ Environment = "STAGING_CHECKOUT_TOKEN"; Key = "staging_checkout_token" }
        )
        foreach ($mapping in $secretMappings) {
            $versionArgs += @(
                "--secret",
                "environment-variable=$($mapping.Environment),id=$LockboxSecretId,version-id=$LockboxVersionId,key=$($mapping.Key)"
            )
        }
    }
    $versionArgs += "--format", "json"

    & $YcExecutable @versionArgs
    if ($LASTEXITCODE -ne 0) { throw "Yandex Cloud Function version creation failed." }
} finally {
    Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
}

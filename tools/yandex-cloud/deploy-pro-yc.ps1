param(
    [string]$FunctionName = "soundo-pro-yc-test",
    [string]$Runtime = "nodejs22",
    [string]$Memory = "256m",
    [string]$ExecutionTimeout = "15s",
    [string]$ServiceAccountId = "aje2g4q3bb3mkdtc9kab",
    [string]$YdbEndpoint = "grpcs://ydb.serverless.yandexcloud.net:2135",
    [string]$YdbDatabase = "/ru-central1/b1g30o5bjql2fllmjpng/etn348c95q1gqj2v3bak",
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$backendDir = Join-Path $repoRoot "backend-pro-yc"
$stage = Join-Path $env:TEMP ("soundo-yc-pkg-" + [guid]::NewGuid().ToString("N"))
$zipPath = Join-Path $env:TEMP ("soundo-yc-pkg-" + [guid]::NewGuid().ToString("N") + ".zip")

try {
    New-Item -ItemType Directory -Path $stage | Out-Null
    Copy-Item (Join-Path $backendDir "index.js") $stage
    Copy-Item (Join-Path $backendDir "package.json") $stage
    Copy-Item (Join-Path $backendDir "package-lock.json") $stage
    Copy-Item -Recurse (Join-Path $backendDir "src") (Join-Path $stage "src")

    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::Open($zipPath, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        Get-ChildItem -Path $stage -Recurse -File | ForEach-Object {
            $rel = $_.FullName.Substring($stage.Length + 1).Replace('\', '/')
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $rel, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }
    $sizeBytes = (Get-Item $zipPath).Length
    Write-Output "Package size: $sizeBytes bytes ($([math]::Round($sizeBytes / 1024, 2)) KB)"
    if ($sizeBytes -gt 3500000) {
        throw "Package exceeds Yandex Cloud Functions 3.5 MB direct upload limit ($sizeBytes bytes)"
    }
    if ($DryRun) {
        Write-Output "DryRun=true: skipping yc serverless function version create."
        return
    }

    & yc serverless function version create `
        --function-name $FunctionName `
        --runtime $Runtime `
        --entrypoint index.handler `
        --memory $Memory `
        --execution-timeout $ExecutionTimeout `
        --service-account-id $ServiceAccountId `
        --source-path $zipPath `
        --environment "YDB_ENDPOINT=$YdbEndpoint,YDB_DATABASE=$YdbDatabase,PAYMENTS_ENABLED=false,YOOKASSA_EXPECT_TEST=true,YK_MOBILE_TOKEN_PAYMENTS_CONFIRMED=true" `
        --format json
} finally {
    Remove-Item -Recurse -Force $stage -ErrorAction SilentlyContinue
    Remove-Item -Force $zipPath -ErrorAction SilentlyContinue
}

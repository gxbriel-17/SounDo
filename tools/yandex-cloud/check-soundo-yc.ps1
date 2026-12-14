param(
    [string]$ExpectedCloudId = "b1gisrt39j0ml7jhopk7",
    [string]$ExpectedFolderId = "b1gm377q21i8m4ukebi0"
)

$ErrorActionPreference = "Stop"

$ycCommand = Get-Command yc -ErrorAction SilentlyContinue
if ($ycCommand) {
    $yc = $ycCommand.Source
} else {
    $candidate = Join-Path $env:USERPROFILE "yandex-cloud\bin\yc.exe"
    if (-not (Test-Path -LiteralPath $candidate)) {
        throw "Yandex Cloud CLI not found. Install the official yc CLI and run yc init."
    }
    $yc = $candidate
}

Write-Output "== CLI =="
& $yc version

$cloudId = (& $yc config get cloud-id).Trim()
$folderId = (& $yc config get folder-id).Trim()
if ($cloudId -ne $ExpectedCloudId -or $folderId -ne $ExpectedFolderId) {
    throw "Active yc profile points at an unexpected cloud/folder. No changes were made."
}

Write-Output "== Active scope =="
Write-Output "cloud-id: $cloudId"
Write-Output "folder-id: $folderId"

Write-Output "== Read-only inventory =="
& $yc resource-manager cloud list --format yaml
& $yc resource-manager folder list --cloud-id $cloudId --format yaml
& $yc iam service-account list --folder-id $folderId --format yaml
& $yc serverless function list --folder-id $folderId --format yaml
& $yc serverless api-gateway list --folder-id $folderId --format yaml
& $yc ydb database list --folder-id $folderId --format yaml

Write-Output "Inventory complete. This script does not create or modify resources and does not print credential material."

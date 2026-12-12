# Local developer-tool bootstrap. Inspect by default. Explicit flags install only owner-approved official tools.
[CmdletBinding()]
param(
    [string[]]$InstallSkills = @(),
    [switch]$InstallAndroidPlugin,
    [switch]$InstallContext7Plugin
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$manifest = Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'toolchain.json') | ConvertFrom-Json
function Invoke-Checked {
    param([string]$Tool, [string[]]$Arguments)
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Tool returned exit code $LASTEXITCODE. Inspect locally; do not print secrets." }
}
Push-Location -LiteralPath $root
try {
    & (Join-Path $PSScriptRoot 'doctor.ps1')
    $android = Get-Command android -ErrorAction SilentlyContinue
    $codex = Get-Command codex -ErrorAction SilentlyContinue
    Write-Output ('Approved Android skills: ' + ($manifest.officialAndroidSkills -join ', '))
    if ($InstallSkills.Count -gt 0) {
        foreach ($skill in $InstallSkills) {
            if ($skill -cnotin $manifest.officialAndroidSkills) { throw "Skill not in approved manifest: $skill" }
        }
        if (-not $android) { throw 'Official Android CLI missing. Install via https://developer.android.com/tools/agents/android-cli/download or the official plugin; then retry.' }
        # The caller must first inspect installed skills; do not pass an installed/customized skill.
        Invoke-Checked -Tool $android.Source -Arguments @('skills','add','--help')
        foreach ($skill in ($InstallSkills | Select-Object -Unique)) {
            Invoke-Checked -Tool $android.Source -Arguments @('skills','add','--agent=codex',$skill)
        }
    }
    if ($InstallAndroidPlugin -or $InstallContext7Plugin) {
        if (-not $codex) { throw 'Codex CLI unavailable. Use the supported Codex desktop plugin UI instead.' }
        Invoke-Checked -Tool $codex.Source -Arguments @('plugin','--help')
        if ($InstallAndroidPlugin) {
            Invoke-Checked -Tool $codex.Source -Arguments @('plugin','marketplace','add',$manifest.androidPlugin.marketplace)
            Invoke-Checked -Tool $codex.Source -Arguments @('plugin','add',$manifest.androidPlugin.name)
        }
        if ($InstallContext7Plugin) {
            Invoke-Checked -Tool $codex.Source -Arguments @('plugin','marketplace','add',$manifest.context7Plugin.marketplace)
            Invoke-Checked -Tool $codex.Source -Arguments @('plugin','add',$manifest.context7Plugin.name)
        }
    }
    if ($android) { Write-Output 'Next: inspect locally: android skills list --agent=codex' }
    if ($codex) { Write-Output 'Next: inspect locally: codex mcp list' }
    Write-Output 'Restart/open a trusted session after changes. Execute real smoke calls as documented in BOOTSTRAP.md. No successful MCP call or skill activation is claimed by this script.'
} finally { Pop-Location }

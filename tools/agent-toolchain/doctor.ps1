# Read-only local inventory; does not install, connect, execute discovered tools, or expose config secrets.
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '../..')
$tools = @('git','gh','codex','android','adb','java','python','node','npm','npx','rg','trace_processor_shell','ffmpeg')
foreach ($name in $tools) {
    $available = $null -ne (Get-Command $name -ErrorAction SilentlyContinue)
    Write-Output ("tool {0}: {1}" -f $name, $(if ($available) { 'AVAILABLE' } else { 'MISSING' }))
}
foreach ($name in @('ANDROID_HOME','ANDROID_SDK_ROOT','JAVA_HOME')) {
    $value = [Environment]::GetEnvironmentVariable($name)
    Write-Output ("env {0}: {1}" -f $name, $(if ([string]::IsNullOrWhiteSpace($value)) { 'UNSET' } else { 'SET (value hidden)' }))
}
foreach ($dir in @('.agents/skills','.codex/agents')) {
    $path = Join-Path $root $dir
    if (Test-Path -LiteralPath $path) {
        Get-ChildItem -LiteralPath $path -Recurse -File | Where-Object { $_.Name -eq 'SKILL.md' -or $_.Extension -eq '.toml' } | ForEach-Object {
            $relative = $_.FullName.Substring($root.Path.Length + 1)
            Write-Output ("project candidate: {0}" -f $relative)
        }
    }
}
Write-Output 'NOT VERIFIED: global MCP, actual skill activation, credentials, tool versions, connected devices, runtime tests. Verify in current agent client according to docs/agents/TOOLCHAIN.md.'

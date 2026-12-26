$ErrorActionPreference = "Stop"

$backendReport = ".\backend\target\site\jacoco\jacoco.xml"
$frontendReport = ".\frontend\coverage\coverage-summary.json"
$output = ".\frontend\public\coverage"

if (!(Test-Path $backendReport)) {
    throw "Backend JaCoCo report not found. Run mvn clean verify in backend first."
}

if (!(Test-Path $frontendReport)) {
    throw "Frontend coverage report not found. Run npm.cmd run coverage in frontend first."
}

New-Item -ItemType Directory -Force $output | Out-Null

# Backend coverage
[xml]$xml = Get-Content $backendReport

$backendCounters = @{}

foreach ($counter in $xml.report.counter) {
    $covered = [int]$counter.covered
    $missed = [int]$counter.missed
    $total = $covered + $missed

    $backendCounters[$counter.type.ToLower()] = @{
        covered = $covered
        total = $total
        percentage = if ($total -gt 0) {
            [math]::Round($covered * 100 / $total, 2)
        } else { 0 }
    }
}
$backendFiles = @()

foreach ($package in $xml.report.package) {
    foreach ($source in $package.sourcefile) {
        $lineCounter = $source.counter |
            Where-Object { $_.type -eq "LINE" } |
            Select-Object -First 1

        if ($lineCounter) {
            $covered = [int]$lineCounter.covered
            $missed = [int]$lineCounter.missed
            $total = $covered + $missed

            $backendFiles += @{
                file = "$($package.name.Replace('/', '.')).$($source.name)"
                covered = $covered
                total = $total
                percentage = if ($total -gt 0) {
                    [math]::Round($covered * 100 / $total, 2)
                } else { 0 }
            }
        }
    }
}
$backendData = @{
    generatedAt = (Get-Date).ToString("o")
    metrics = $backendCounters
    files = $backendFiles
}

$backendData | ConvertTo-Json -Depth 10 |
    Set-Content "$output\backend.json" -Encoding utf8

# Frontend coverage
$frontendData = Get-Content $frontendReport -Raw | ConvertFrom-Json

$frontendFiles = @()

foreach ($property in $frontendData.PSObject.Properties) {
    if ($property.Name -eq "total") { continue }

    $item = $property.Value

    $frontendFiles += @{
        file = $property.Name
        statements = $item.statements.pct
        branches = $item.branches.pct
        functions = $item.functions.pct
        lines = $item.lines.pct
    }
}

$frontendResult = @{
    generatedAt = (Get-Date).ToString("o")
    metrics = $frontendData.total
    files = $frontendFiles
}

$frontendResult | ConvertTo-Json -Depth 10 |
    Set-Content "$output\frontend.json" -Encoding utf8

Write-Host "`nCoverage data generated successfully!" -ForegroundColor Green
Write-Host "Backend: $output\backend.json"
Write-Host "Frontend: $output\frontend.json"
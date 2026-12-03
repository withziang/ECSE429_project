# Windows version of run_with_monitoring.sh: starts a fresh server, runs one experiment and logs
# typeperf (whole machine) and the server process's CPU and memory once a second to performance-results/monitoring/.
param([Parameter(Mandatory = $true)][ValidateSet("todos", "projects", "categories")][string]$Resource)
$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot)
$mon = "performance-results/monitoring"
New-Item -ItemType Directory -Force $mon | Out-Null
mvn -q test-compile

$server = Start-Process java -ArgumentList "-jar", "src/runTodoManagerRestAPI-1.5.5.jar" -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput "$mon/$Resource-server.txt" -RedirectStandardError "$mon/$Resource-server-errors.txt"
while ($true) {
    try { Invoke-WebRequest http://localhost:4567/todos -UseBasicParsing -TimeoutSec 1 | Out-Null; break }
    catch { Start-Sleep -Milliseconds 500 }
}

$typeperf = Start-Process typeperf -PassThru -WindowStyle Hidden -ArgumentList `
    '"\Processor(_Total)\% Processor Time"', '"\Memory\Available MBytes"', "-si", "1", "-y", "-o", "$mon/$Resource-typeperf.csv"
$process = Start-Job -ArgumentList $server.Id, "$PWD/$mon/$Resource-server-process.csv" -ScriptBlock {
    param($id, $out)
    "time,cpuPercentOfOneCore,residentMemoryMb" | Set-Content $out
    $lastCpu = (Get-Process -Id $id).TotalProcessorTime.TotalSeconds
    $lastTime = Get-Date
    while ($true) {
        Start-Sleep -Seconds 1
        $server = Get-Process -Id $id
        $cpu = $server.TotalProcessorTime.TotalSeconds
        $time = Get-Date
        $percent = ($cpu - $lastCpu) / ($time - $lastTime).TotalSeconds * 100
        "{0:HH:mm:ss},{1:F1},{2:F0}" -f $time, $percent, ($server.WorkingSet64 / 1MB) | Add-Content $out
        $lastCpu = $cpu
        $lastTime = $time
    }
}

try {
    mvn -q exec:java "-Dexec.mainClass=performance.PerformanceExperiment" "-Dexec.classpathScope=test" "-Dexec.args=$Resource" |
        Tee-Object "$mon/$Resource-console.txt"
} finally {
    Stop-Job $process; Remove-Job $process
    Stop-Process -Id $typeperf.Id
    try { Invoke-WebRequest http://localhost:4567/shutdown -UseBasicParsing -TimeoutSec 2 | Out-Null } catch { }
}

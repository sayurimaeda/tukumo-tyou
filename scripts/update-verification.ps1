$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

class VerificationUpdateException : System.Exception {
    VerificationUpdateException([string] $message) : base($message) {}
}

$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$context = 'desktop-linux'
$container = 'tukumo-stage3-verification'
$volume = '01652da67e37aa5e33a228f33c9603e6e46bdb1862647c9e94ff10ba68f559c9'
$database = 'jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify'
$port = 8083
$stateDir = Join-Path $root 'target\verification-update'
$stateFile = Join-Path $stateDir 'active.json'
$runId = [guid]::NewGuid().ToString('N')
$outputDir = Join-Path $stateDir $runId
$temporaryPom = Join-Path $root ".verification-build-$runId.xml"
$stage = 'workspace preparation'
$lock = $null
$newProcess = $null
$oldStopped = $false
$old = $null
$exitCode = 1

function Invoke-VerificationDocker {
    param([string[]] $DockerArgs, [string] $Failure)
    $output = & docker --context $context @DockerArgs 2>$null
    if ($LASTEXITCODE -ne 0) { throw [VerificationUpdateException]::new($Failure) }
    $output
}

function Get-ListenerOwners {
    # A failed TCP-table query must never be interpreted as a free port.
    [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object Port -eq $port | ForEach-Object {
            Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction Stop |
                Select-Object -ExpandProperty OwningProcess -Unique
        } | Sort-Object -Unique
}

function Test-VerificationTcp {
    $client = [Net.Sockets.TcpClient]::new()
    try { $client.Connect('127.0.0.1', 33383); return $true }
    catch { return $false }
    finally { $client.Dispose() }
}

function Get-LaunchArguments([string] $Jar) {
    '-jar "' + $Jar + '" --server.address=127.0.0.1 --server.port=8083' +
        ' --spring.datasource.url=' + $database +
        ' --spring.datasource.username=root --spring.ai.mcp.server.enabled=false'
}

function Get-ManagedApp {
    $owners = @(Get-ListenerOwners)
    if ($owners.Count -eq 0) { return $null }
    if ($owners.Count -ne 1 -or !(Test-Path -LiteralPath $stateFile -PathType Leaf)) {
        throw [VerificationUpdateException]::new('8083 is occupied by an unmanaged process. Verify and stop it manually before retrying.')
    }
    $state = Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
    $jarPath = [IO.Path]::GetFullPath([string]$state.jar)
    $jarPattern = '^' + [regex]::Escape($stateDir) + '\\[0-9a-f]{32}\\tukumo-tyou-0\.0\.1-SNAPSHOT\.jar$'
    if ($jarPath -notmatch $jarPattern -or !(Test-Path -LiteralPath $jarPath -PathType Leaf) -or
            $state.pid -ne $owners[0] -or $state.arguments -cne (Get-LaunchArguments $jarPath)) {
        throw [VerificationUpdateException]::new('The 8083 listener does not match the saved verification launch.')
    }
    $process = Get-Process -Id $owners[0]
    $details = Get-CimInstance Win32_Process -Filter "ProcessId=$($process.Id)"
    $suffix = [regex]::Escape(' ' + $state.arguments)
    if ($process.StartTime.ToUniversalTime().Ticks.ToString() -ne $state.started -or
            $details.ExecutablePath -ine $state.java -or $details.Name -ine 'java.exe' -or
            $details.CommandLine -notmatch ($suffix + '$')) {
        throw [VerificationUpdateException]::new('The PID, start time, Java executable or absolute JAR path cannot be verified.')
    }
    [pscustomobject]@{ process = $process; state = $state }
}

function Start-VerificationApp($launch) {
    $info = [Diagnostics.ProcessStartInfo]::new()
    $info.FileName = $launch.java
    $info.Arguments = $launch.arguments
    $info.WorkingDirectory = $root
    $info.UseShellExecute = $false
    $info.CreateNoWindow = $true
    # Drain application output without writing potentially sensitive lines.
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $process = [Diagnostics.Process]::Start($info)
    $process.BeginOutputReadLine()
    $process.BeginErrorReadLine()
    $process
}

function Confirm-VerificationApp($process, $launch) {
    $response = $null
    $deadline = [DateTime]::UtcNow.AddSeconds(90)
    do {
        if ($process.HasExited) { throw [VerificationUpdateException]::new("Java exited during startup (exit $($process.ExitCode)).") }
        $owners = @(Get-ListenerOwners)
        if ($owners.Count -gt 0 -and ($owners.Count -ne 1 -or $owners[0] -ne $process.Id)) {
            throw [VerificationUpdateException]::new('A different process acquired port 8083.')
        }
        if ($owners.Count -eq 1) {
            try {
                $response = Invoke-WebRequest -Uri 'http://127.0.0.1:8083/login' -UseBasicParsing -TimeoutSec 3 -MaximumRedirection 0
                if ($response.StatusCode -eq 200) { break }
            } catch { }
        }
        Start-Sleep -Seconds 1
    } while ([DateTime]::UtcNow -lt $deadline)
    if ($null -eq $response -or $response.StatusCode -ne 200) { throw [VerificationUpdateException]::new('Timed out waiting for /login on 8083.') }
    @{
        pid = $process.Id
        started = $process.StartTime.ToUniversalTime().Ticks.ToString()
        java = $launch.java
        jar = $launch.jar
        arguments = $launch.arguments
    } | ConvertTo-Json | Set-Content -LiteralPath $stateFile -Encoding UTF8
}

try {
    Push-Location -LiteralPath $root
    New-Item -ItemType Directory -Path $stateDir -Force | Out-Null
    $lock = [IO.File]::Open((Join-Path $stateDir 'update.lock'), 'OpenOrCreate', 'ReadWrite', 'None')

    $stage = 'Docker context and Engine'
    Write-Host "[1/5] $stage"
    if ($env:DOCKER_HOST -or ($env:DOCKER_CONTEXT -and $env:DOCKER_CONTEXT -ne $context)) {
        throw [VerificationUpdateException]::new('Docker environment overrides are present. Use the normal desktop-linux terminal.')
    }
    $selected = & docker context show 2>$null
    if ($LASTEXITCODE -ne 0 -or $selected -cne $context) { throw [VerificationUpdateException]::new('Docker CLI must be using desktop-linux.') }
    $endpoint = Invoke-VerificationDocker @('context','inspect',$context,'--format','{{.Endpoints.docker.Host}}') 'Cannot read desktop-linux metadata.'
    if ($endpoint -cne 'npipe:////./pipe/dockerDesktopLinuxEngine') { throw [VerificationUpdateException]::new('desktop-linux does not point to the local Docker Desktop Linux Engine.') }
    $engine = Invoke-VerificationDocker @('info','--format','{{.ServerVersion}}') 'Cannot reach Docker Engine. Check Docker Desktop and your terminal access.'
    if (!$engine) { throw [VerificationUpdateException]::new('Docker Engine did not identify itself.') }

    $stage = 'verification container and MySQL'
    Write-Host "[2/5] $stage"
    $mounts = Invoke-VerificationDocker @('inspect','--type','container','--format','{{json .Mounts}}',$container) 'The existing verification container cannot be inspected.'
    $mountRecords = ConvertFrom-Json -InputObject $mounts
    $dataMount = @($mountRecords | Where-Object Destination -eq '/var/lib/mysql')
    if ($dataMount.Count -ne 1 -or $dataMount[0].Type -ne 'volume' -or $dataMount[0].Name -cne $volume) {
        throw [VerificationUpdateException]::new('The MySQL data mount does not match the recorded verification volume.')
    }
    $ports = Invoke-VerificationDocker @('inspect','--type','container','--format','{{json .HostConfig.PortBindings}}',$container) 'Cannot inspect published ports.'
    $bindings = $ports | ConvertFrom-Json
    $mysql = @($bindings.'3306/tcp')
    if (@($bindings.PSObject.Properties).Count -ne 1 -or $mysql.Count -ne 1 -or
            $mysql[0].HostIp -ne '127.0.0.1' -or $mysql[0].HostPort -ne '33383') {
        throw [VerificationUpdateException]::new('Expected only the loopback verification binding 127.0.0.1:33383.')
    }
    $containerStatus = Invoke-VerificationDocker @('inspect','--type','container','--format','{{.State.Status}}',$container) 'Cannot inspect container state.'
    if ($containerStatus -in @('created', 'exited')) {
        Invoke-VerificationDocker @('start',$container) 'Could not start the existing verification container.' | Out-Null
    } elseif ($containerStatus -ne 'running') { throw [VerificationUpdateException]::new('The verification container is neither running nor stopped.') }

    $credential = @(Invoke-VerificationDocker @('inspect','--type','container','--format',
            '{{range .Config.Env}}{{println .}}{{end}}',$container) 'Cannot read the registered verification settings.' |
        Where-Object { $_.StartsWith('MYSQL_ROOT_PASSWORD=') })
    if ($credential.Count -ne 1 -or $credential[0] -eq 'MYSQL_ROOT_PASSWORD=') { throw [VerificationUpdateException]::new('Registered verification credential missing.') }
    # This task runs in a separate PowerShell process. Discard inherited overrides.
    Get-ChildItem Env: | Where-Object Name -match '^(SPRING_|MYSQL_|SERVER_|JAVA_TOOL_OPTIONS$|JDK_JAVA_OPTIONS$|_JAVA_OPTIONS$|MAVEN_ARGS$|MAVEN_OPTS$)' |
        ForEach-Object { Remove-Item -LiteralPath "Env:$($_.Name)" }
    $env:MYSQL_ROOT_PASSWORD = $credential[0].Substring('MYSQL_ROOT_PASSWORD='.Length)
    $credential = $null
    $env:SPRING_DATASOURCE_URL = $database
    $env:SPRING_DATASOURCE_USERNAME = 'root'
    $env:SPRING_DATASOURCE_PASSWORD = $env:MYSQL_ROOT_PASSWORD
    $env:SERVER_ADDRESS = '127.0.0.1'
    $env:SERVER_PORT = '8083'
    $env:SPRING_AI_MCP_SERVER_ENABLED = 'false'
    $probe = @'
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql -uroot --database=tukumo_stage3_verify --batch --skip-column-names -e 'SELECT 1'
'@
    $deadline = [DateTime]::UtcNow.AddSeconds(40)
    $authenticated = $false
    do {
        if (Test-VerificationTcp) {
            $answer = $probe | & docker --context $context exec -i $container sh 2>$null
            $authenticated = $LASTEXITCODE -eq 0 -and "$answer" -ceq '1'
            if ($authenticated) { break }
        }
        Start-Sleep -Seconds 1
    } while ([DateTime]::UtcNow -lt $deadline)
    if (!$authenticated) { throw [VerificationUpdateException]::new('Verification MySQL did not accept the registered credential, or 33383 is not ready.') }

    $stage = 'all tests and isolated Maven package'
    Write-Host "[3/5] $stage"
    [xml] $pom = Get-Content -LiteralPath (Join-Path $root 'pom.xml') -Raw
    $build = $pom.DocumentElement.SelectSingleNode("*[local-name()='build']")
    if (!$build -or $build.SelectSingleNode("*[local-name()='directory']")) { throw [VerificationUpdateException]::new('Unexpected POM build layout.') }
    $directory = $pom.CreateElement('directory', $pom.DocumentElement.NamespaceURI)
    $directory.InnerText = $outputDir
    $null = $build.PrependChild($directory)
    $pom.Save($temporaryPom)
    $summary = $null
    $buildSuccess = $false
    & .\mvnw.cmd -B -f $temporaryPom '-DskipTests=false' '-Dmaven.test.skip=false' '-Dsurefire.useFile=false' '-Dsurefire.disableXmlReport=true' package 2>$null |
        ForEach-Object {
            if ($_ -match '^\[INFO\] Tests run: ([0-9]+), Failures: ([0-9]+), Errors: ([0-9]+), Skipped: ([0-9]+)\s*$') {
                $script:summary = [int[]]@($Matches[1], $Matches[2], $Matches[3], $Matches[4])
                Write-Host $_
            }
            if ($_ -match '^\[INFO\] BUILD SUCCESS\s*$') { $script:buildSuccess = $true }
            if ($_ -match '^\[INFO\] --- ([a-zA-Z0-9:._-]+) .* @ tukumo-tyou ---$') {
                Write-Host ("Maven: " + $Matches[1])
            }
        }
    $jar = Join-Path $outputDir 'tukumo-tyou-0.0.1-SNAPSHOT.jar'
    if ($LASTEXITCODE -ne 0 -or !$buildSuccess -or !$summary -or $summary[0] -lt 1 -or
            $summary[1] -ne 0 -or $summary[2] -ne 0 -or $summary[3] -ne 0 -or !(Test-Path -LiteralPath $jar -PathType Leaf)) {
        throw [VerificationUpdateException]::new('Maven did not produce a successful, unskipped test run and a new JAR. The old app has not been stopped.')
    }
    Write-Host 'BUILD SUCCESS'

    $stage = '8083 ownership and replacement'
    Write-Host "[4/5] $stage"
    $java = (Get-Command java.exe -CommandType Application).Source
    $launch = @{ java = $java; jar = $jar; arguments = Get-LaunchArguments $jar }
    $old = Get-ManagedApp
    if ($null -ne $old) {
        if (!(Test-Path -LiteralPath $old.state.java -PathType Leaf)) { throw [VerificationUpdateException]::new('The previous Java executable is unavailable for rollback.') }
        $old.process.Kill()
        $oldStopped = $true
        if (!$old.process.WaitForExit(10000)) { throw [VerificationUpdateException]::new('The old Java process did not stop within 10 seconds.') }
    }
    if (@(Get-ListenerOwners).Count -ne 0) { throw [VerificationUpdateException]::new('8083 did not become available.') }

    $stage = 'new app startup'
    Write-Host "[5/5] $stage"
    $newProcess = Start-VerificationApp $launch
    Confirm-VerificationApp $newProcess $launch
    Write-Host "Verification app is ready at http://127.0.0.1:8083/login (PID $($newProcess.Id))."
    $exitCode = 0
} catch {
    # Only messages written by this script are safe to print.
    $message = if ($_.Exception -is [VerificationUpdateException]) { $_.Exception.Message } else { 'A system or tool operation failed. Raw output is suppressed.' }
    Write-Host "Update stopped at ${stage}: $message"
    if ($null -ne $newProcess -and !$newProcess.HasExited) {
        try { $newProcess.Kill(); $null = $newProcess.WaitForExit(10000) }
        catch { Write-Host 'The new process could not be stopped. Check its state manually.' }
    }
    if ($oldStopped) {
        $restored = $null
        try {
            if (@(Get-ListenerOwners).Count -ne 0) { throw [VerificationUpdateException]::new('8083 is occupied.') }
            $restored = Start-VerificationApp $old.state
            Confirm-VerificationApp $restored $old.state
            Write-Host "Previous version restored (PID $($restored.Id))."
        } catch {
            if ($null -ne $restored -and !$restored.HasExited) {
                try { $restored.Kill() } catch { }
            }
            Write-Host 'Previous version could not be restored. The previous JAR and launch record are retained.'
        }
    }
} finally {
    Remove-Item Env:MYSQL_ROOT_PASSWORD, Env:SPRING_DATASOURCE_PASSWORD -ErrorAction SilentlyContinue
    if (Test-Path -LiteralPath $temporaryPom) { Remove-Item -LiteralPath $temporaryPom -ErrorAction SilentlyContinue }
    if ($null -ne $lock) { $lock.Dispose() }
    Pop-Location
}
exit $exitCode

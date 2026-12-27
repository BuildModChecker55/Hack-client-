$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Set-Location -LiteralPath $PSScriptRoot
$tools = Join-Path $PSScriptRoot '.tools'
New-Item -ItemType Directory -Force $tools | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Get-JavaMajor($dir) {
    if (-not $dir) { return 0 }
    $javac = Join-Path $dir 'bin\javac.exe'
    if (-not (Test-Path -LiteralPath $javac)) { return 0 }
    if ((& $javac -version | Out-String) -match 'javac (\d+)') { return [int]$Matches[1] }
    return 0
}

function Find-Jdk {
    $list = @($env:JAVA_HOME)
    $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($cmd) { $list += Split-Path (Split-Path $cmd.Source) }
    $roots = "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium",
             "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Zulu",
             "$env:ProgramFiles\Amazon Corretto", "$env:USERPROFILE\.jdks", $tools
    foreach ($r in $roots) {
        if (Test-Path -LiteralPath $r) { $list += (Get-ChildItem -LiteralPath $r -Directory).FullName }
    }
    foreach ($d in $list) {
        $v = Get-JavaMajor $d
        if ($v -ge 21 -and $v -le 25) { return $d }
    }
    return $null
}

try {
    # 1. Alamat server (dipakai untuk mengunci fitur tes)
    $java = Join-Path $PSScriptRoot 'src\main\java\id\intip\Cheats.java'
    $code = [IO.File]::ReadAllText($java)
    if ($code.Contains('"ganti-nama-server.aternos.me"')) {
        $addr = (Read-Host 'Alamat server Aternos teman (Enter = lewati)').Trim().ToLower().Split(':')[0]
        if ($addr -match '^[a-z0-9.-]+$') {
            $code = $code.Replace('"ganti-nama-server.aternos.me"', '"' + $addr + '"')
            [IO.File]::WriteAllText($java, $code, $utf8)
        }
    }

    # 2. Java
    $jdk = Find-Jdk
    if (-not $jdk) {
        Write-Host 'JDK 21 tidak ada, mengunduh...'
        $arch = 'x64'
        if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { $arch = 'aarch64' }
        $zip = Join-Path $tools 'jdk.zip'
        Invoke-WebRequest -UseBasicParsing -OutFile $zip -Uri "https://api.adoptium.net/v3/binary/latest/21/ga/windows/$arch/jdk/hotspot/normal/eclipse"
        Expand-Archive -LiteralPath $zip -DestinationPath $tools -Force
        Remove-Item -LiteralPath $zip
        $jdk = Find-Jdk
        if (-not $jdk) { throw 'JDK gagal dipasang' }
    }
    Write-Host "Pakai Java: $jdk"

    # 3. Gradle
    $ver = '9.5.1'
    $gradle = Join-Path $tools "gradle-$ver\bin\gradle.bat"
    if (-not (Test-Path -LiteralPath $gradle)) {
        Write-Host "Mengunduh Gradle $ver..."
        $url = "https://services.gradle.org/distributions/gradle-$ver-bin.zip"
        $zip = Join-Path $tools 'gradle.zip'
        Invoke-WebRequest -UseBasicParsing -OutFile $zip -Uri $url
        $sum = (New-Object Net.WebClient).DownloadString("$url.sha256").Trim()
        if ((Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash -ne $sum) { throw 'File Gradle rusak, coba lagi' }
        Expand-Archive -LiteralPath $zip -DestinationPath $tools -Force
        Remove-Item -LiteralPath $zip
    }

    # 4. Build
    $env:JAVA_HOME = $jdk
    Write-Host 'Build dimulai. Pertama kali lama, jangan ditutup.'
    $ErrorActionPreference = 'Continue'
    & $gradle build --no-daemon 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath 'build-log.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Build gagal. Kirim isi build-log.txt' }

    New-Item -ItemType Directory -Force 'HASIL' | Out-Null
    Get-ChildItem 'build\libs\*.jar' | Where-Object { $_.Name -notlike '*-sources.jar' } |
        Copy-Item -Destination 'HASIL' -Force
    Write-Host 'BERHASIL. File jar ada di folder HASIL.' -ForegroundColor Green
    Invoke-Item 'HASIL'
} catch {
    Write-Host "GAGAL: $($_.Exception.Message)" -ForegroundColor Red
}

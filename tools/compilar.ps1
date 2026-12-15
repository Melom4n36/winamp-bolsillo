<#
.SYNOPSIS
  Compilación local reproducible de Kosmofonic (Windows PowerShell 5.1 o PowerShell 7).

.DESCRIPTION
  Detecta JDK, Android SDK/NDK/CMake y Gradle; descarga projectM, presets y texturas en las revisiones
  EXACTAS de recursos.lock.json; ejecuta pruebas y lint; genera el APK y mide su tamaño. Usa la caché
  de Gradle (~/.gradle) y no descarga nada que ya tengas.

  NUNCA cambia nada del sistema sin que lo pidas (-InstalarFaltantes, -AceptarLicencias, -CrearWrapper).
  NUNCA guarda llaves de firma ni contraseñas. No toca main ni sube nada a GitHub.

.EXAMPLE
  .\tools\compilar.ps1 -Accion Verificar          # solo revisa tu equipo (no instala ni descarga)
  .\tools\compilar.ps1                            # todo: recursos, pruebas, lint y APK experimental
  .\tools\compilar.ps1 -Variante Release          # APK estable (misma firma de hoy)
  .\tools\compilar.ps1 -Accion Pruebas -Robolectric
#>
[CmdletBinding()]
param(
    [ValidateSet('Verificar', 'Recursos', 'Pruebas', 'Lint', 'Apk', 'Todo')] [string]$Accion = 'Todo',
    [ValidateSet('Experimental', 'Release')] [string]$Variante = 'Experimental',
    [int]$NumeroCompilacion = 0,
    [switch]$Robolectric,
    [switch]$ActualizarLineaBaseLint,
    [switch]$InstalarFaltantes,
    [switch]$AceptarLicencias,
    [switch]$CrearWrapper,
    [switch]$ForzarRecursos,
    [switch]$IgnorarRutasLargas,
    [string]$LlaveProduccion = ''
)

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'

$Raiz = Split-Path -Parent $PSScriptRoot
$Lock = Get-Content -Raw -LiteralPath (Join-Path $Raiz 'recursos.lock.json') | ConvertFrom-Json
$Cache = Join-Path $Raiz '.recursos-cache'
$Salidas = Join-Path $Raiz 'salidas'
$Assets = Join-Path $Raiz 'app\src\main\assets'
$EsWindows = ($env:OS -eq 'Windows_NT')
$script:FirmaProduccion = $false
$Resumen = [ordered]@{ inicio = (Get-Date).ToString('o'); accion = $Accion; variante = $Variante; pasos = [ordered]@{} }

function Info([string]$m) { Write-Host "  $m" }
function Titulo([string]$m) { Write-Host ""; Write-Host "== $m" -ForegroundColor Cyan }
function Bien([string]$m) { Write-Host "  [OK]    $m" -ForegroundColor Green }
function Aviso([string]$m) { Write-Host "  [AVISO] $m" -ForegroundColor Yellow }
function Falta([string]$m) { Write-Host "  [FALTA] $m" -ForegroundColor Red }
function Detener([string]$m) { Write-Host ""; Write-Host "  [ERROR] $m" -ForegroundColor Red; throw $m }

# Ejecuta un programa nativo. -Mostrar: la salida va directo a la consola. Si no, se captura.
function Invoke-Nativo {
    param([string]$Exe, [string[]]$Argumentos = @(), [string]$Dir = $Raiz, [switch]$Mostrar, [string[]]$Entrada = @())
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $Exe
    $psi.WorkingDirectory = $Dir
    $psi.UseShellExecute = $false
    $psi.Arguments = (($Argumentos | ForEach-Object { if ($_ -match '[\s"]' -or $_ -eq '') { '"' + ($_ -replace '"', '\"') + '"' } else { $_ } }) -join ' ')
    if (-not $Mostrar) { $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true }
    if ($Entrada.Count -gt 0) { $psi.RedirectStandardInput = $true }
    $p = [System.Diagnostics.Process]::Start($psi)
    $errTask = $null
    if (-not $Mostrar) { $errTask = $p.StandardError.ReadToEndAsync() }
    if ($Entrada.Count -gt 0) { foreach ($l in $Entrada) { $p.StandardInput.WriteLine($l) }; $p.StandardInput.Close() }
    $out = ''
    if (-not $Mostrar) { $out = $p.StandardOutput.ReadToEnd() }
    $p.WaitForExit()
    $err = ''
    if ($errTask) { $err = $errTask.Result }
    return [pscustomobject]@{ Codigo = $p.ExitCode; Salida = $out; Error = $err; Todo = ($out + "`n" + $err) }
}

function Buscar-Comando([string]$nombre) {
    $c = Get-Command $nombre -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($c) { return $c.Source }
    return $null
}

# ---------------------------------------------------------------- Detección

function Detectar-Java {
    $cands = New-Object System.Collections.ArrayList
    if ($env:JAVA_HOME) { [void]$cands.Add((Join-Path $env:JAVA_HOME 'bin\java.exe')); [void]$cands.Add((Join-Path $env:JAVA_HOME 'bin/java')) }
    $j = Buscar-Comando 'java'; if ($j) { [void]$cands.Add($j) }
    if ($EsWindows) {
        foreach ($base in @("$env:ProgramFiles\Android\Android Studio\jbr", "$env:ProgramFiles\Android\Android Studio1\jbr")) { [void]$cands.Add((Join-Path $base 'bin\java.exe')) }
        foreach ($patron in @("$env:ProgramFiles\Eclipse Adoptium\jdk-*", "$env:ProgramFiles\Java\jdk-*", "$env:ProgramFiles\Microsoft\jdk-*")) {
            Get-ChildItem -Path $patron -Directory -ErrorAction SilentlyContinue | ForEach-Object { [void]$cands.Add((Join-Path $_.FullName 'bin\java.exe')) }
        }
    }
    foreach ($c in $cands) {
        if (-not (Test-Path -LiteralPath $c)) { continue }
        $r = Invoke-Nativo -Exe $c -Argumentos @('-version')
        if ($r.Todo -match 'version "(\d+)(\.(\d+))?') {
            $mayor = [int]$Matches[1]; if ($mayor -eq 1 -and $Matches[3]) { $mayor = [int]$Matches[3] }
            if ($mayor -ge [int]$Lock.herramientas.jdk_minimo -and $mayor -le 24) {
                return [pscustomobject]@{ Exe = $c; Mayor = $mayor; Home = (Split-Path -Parent (Split-Path -Parent $c)) }
            }
        }
    }
    return $null
}

function Detectar-Sdk {
    $c = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
    $lp = Join-Path $Raiz 'local.properties'
    if (Test-Path -LiteralPath $lp) {
        $l = Get-Content -LiteralPath $lp | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($l) { $c += (($l -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':') }
    }
    if ($env:LOCALAPPDATA) { $c += (Join-Path $env:LOCALAPPDATA 'Android\Sdk') }
    if ($env:HOME) { $c += (Join-Path $env:HOME 'Android/Sdk') }
    foreach ($d in $c) { if ($d -and (Test-Path -LiteralPath $d)) { return (Resolve-Path -LiteralPath $d).Path } }
    return $null
}

function Detectar-Sdkmanager([string]$sdk) {
    if (-not $sdk) { return $null }
    foreach ($rel in @('cmdline-tools\latest\bin\sdkmanager.bat', 'cmdline-tools\latest\bin\sdkmanager', 'tools\bin\sdkmanager.bat')) {
        $p = Join-Path $sdk $rel
        if (Test-Path -LiteralPath $p) { return $p }
    }
    return $null
}

function Estado-Componentes([string]$sdk) {
    $ndk = [string]$Lock.herramientas.ndk
    $cm = [string]$Lock.herramientas.cmake
    $pl = [string]$Lock.herramientas.plataforma_android
    $bt = $null
    if ($sdk -and (Test-Path -LiteralPath (Join-Path $sdk 'build-tools'))) { $bt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Directory | Where-Object { $_.Name -like "$pl.*" } | Select-Object -First 1 }
    return [ordered]@{
        "ndk;$ndk"                = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "ndk\$ndk\source.properties")))
        "cmake;$cm"               = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "cmake\$cm")))
        "platforms;android-$pl"   = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "platforms\android-$pl")))
        "build-tools;$pl.0.0"     = [bool]$bt
    }
}

function Detectar-Gradle {
    $w = Join-Path $Raiz $(if ($EsWindows) { 'gradlew.bat' } else { 'gradlew' })
    if (Test-Path -LiteralPath $w) { return [pscustomobject]@{ Exe = $w; Origen = 'wrapper del repo'; Version = 'según gradle-wrapper.properties' } }
    $g = Buscar-Comando 'gradle'
    $vOk = ([string]$Lock.herramientas.gradle)
    if ($g) {
        $r = Invoke-Nativo -Exe $g -Argumentos @('--version')
        if ($r.Todo -match 'Gradle (\d+)\.(\d+)') {
            $maj = [int]$Matches[1]; $min = [int]$Matches[2]
            if ($maj -eq 8 -and $min -ge 13) { return [pscustomobject]@{ Exe = $g; Origen = 'gradle del PATH'; Version = "$maj.$min" } }
        }
    }
    $dir = Join-Path $env:USERPROFILE ".kosmofonic\gradle-$vOk"
    $exe = Join-Path $dir $(if ($EsWindows) { "gradle-$vOk\bin\gradle.bat" } else { "gradle-$vOk/bin/gradle" })
    if (Test-Path -LiteralPath $exe) { return [pscustomobject]@{ Exe = $exe; Origen = 'caché de Kosmofonic'; Version = $vOk } }
    return $null
}

function Instalar-Gradle {
    $v = [string]$Lock.herramientas.gradle
    $dir = Join-Path $env:USERPROFILE ".kosmofonic\gradle-$v"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $zip = Join-Path $dir "gradle-$v-bin.zip"
    $url = "https://services.gradle.org/distributions/gradle-$v-bin.zip"
    Info "Descargando Gradle $v (una sola vez, ~130 MB)…"
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    (New-Object Net.WebClient).DownloadFile($url, $zip)
    $esperado = ((New-Object Net.WebClient).DownloadString("$url.sha256")).Trim().Split(' ')[0].ToLower()
    $real = (Get-FileHash -Algorithm SHA256 -LiteralPath $zip).Hash.ToLower()
    if ($esperado -ne $real) { Remove-Item -Force $zip; Detener "La suma de verificación de Gradle no coincide ($real ≠ $esperado). No se usó." }
    Expand-Archive -LiteralPath $zip -DestinationPath $dir -Force
    Remove-Item -Force $zip
    Bien "Gradle $v instalado en $dir (verificado con SHA-256)"
}

function Rutas-Largas {
    # El proyecto trae presets con nombres de hasta ~180 caracteres: con las carpetas de Gradle se pasan de 260.
    $largo = $false
    if ($EsWindows) {
        $v = $null
        try { $v = (Get-ItemProperty -Path 'HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem' -Name LongPathsEnabled -ErrorAction Stop).LongPathsEnabled } catch { }
        $largo = ($v -eq 1)
    } else { $largo = $true }
    return [pscustomobject]@{ Habilitado = $largo; LargoRaiz = $Raiz.Length }
}

# ---------------------------------------------------------------- Verificar

function Paso-Verificar {
    Titulo 'Revisión de tu equipo (no instala ni descarga nada)'
    $r = [ordered]@{}
    $git = Buscar-Comando 'git'
    if ($git) { Bien "git: $git" } else { Falta 'git no está instalado (https://git-scm.com)' }
    $r.git = [bool]$git

    $java = Detectar-Java
    if ($java) { Bien "JDK $($java.Mayor): $($java.Exe)" } else { Falta "No encontré un JDK $($Lock.herramientas.jdk_minimo)–24. Android Studio trae uno (carpeta jbr)." }
    $r.jdk = if ($java) { $java.Mayor } else { $null }

    $sdk = Detectar-Sdk
    if ($sdk) { Bien "Android SDK: $sdk" } else { Falta 'No encontré el Android SDK (Android Studio → SDK Manager, o define ANDROID_HOME).' }
    $r.sdk = $sdk
    $sm = Detectar-Sdkmanager $sdk
    if ($sm) { Bien "sdkmanager: $sm" } elseif ($sdk) { Aviso 'Falta "Android SDK Command-line Tools" (SDK Manager → SDK Tools). Sin eso no puedo instalar NDK/CMake por ti.' }

    $comp = Estado-Componentes $sdk
    foreach ($k in $comp.Keys) { if ($comp[$k]) { Bien $k } else { Falta "$k (se instala con -InstalarFaltantes)" } }
    $r.componentes = $comp

    $gr = Detectar-Gradle
    if ($gr) { Bien "Gradle: $($gr.Origen) ($($gr.Version))" } else { Aviso "Gradle $($Lock.herramientas.gradle) no está: se descargará a ~\.kosmofonic con verificación SHA-256 (o usa -CrearWrapper desde otro Gradle 8.13+)." }
    $r.gradle = if ($gr) { $gr.Origen } else { $null }

    $rl = Rutas-Largas
    if ($rl.Habilitado) { Bien 'Rutas largas de Windows habilitadas' }
    else {
        Falta 'Rutas largas de Windows DESACTIVADAS. Kosmofonic trae presets con nombres de ~180 caracteres y la compilación fallará o empaquetará mal.'
        Info '  Actívalas (PowerShell como administrador, y reinicia):'
        Info '  New-ItemProperty -Path HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem -Name LongPathsEnabled -Value 1 -PropertyType DWORD -Force'
        Info '  y: git config --global core.longpaths true'
    }
    if ($rl.LargoRaiz -gt 30) { Aviso "La carpeta del proyecto es larga ($($rl.LargoRaiz) caracteres). Mejor clónalo en algo corto como C:\k\kosmofonic." }
    $r.rutas_largas = $rl.Habilitado

    $libre = $null
    try { $libre = [math]::Round((Get-PSDrive -Name $Raiz.Substring(0, 1)).Free / 1GB, 1) } catch { }
    if ($libre -ne $null) { if ($libre -lt 15) { Aviso "Espacio libre: $libre GB (se recomiendan 15 GB)" } else { Bien "Espacio libre: $libre GB" } }
    $r.espacio_libre_gb = $libre
    $Resumen.pasos.verificar = $r
    return @{ Java = $java; Sdk = $sdk; Sdkmanager = $sm; Gradle = $gr; Componentes = $comp; Git = $git; Rutas = $rl }
}

function Paso-InstalarFaltantes($ctx) {
    $faltan = @($ctx.Componentes.Keys | Where-Object { -not $ctx.Componentes[$_] })
    if ($faltan.Count -eq 0) { return }
    if (-not $InstalarFaltantes) { Detener "Faltan componentes del SDK: $($faltan -join ', '). Vuelve a ejecutar con -InstalarFaltantes (y -AceptarLicencias si aún no aceptaste las licencias de Android)." }
    if (-not $ctx.Sdkmanager) { Detener 'No hay sdkmanager. Instala "Android SDK Command-line Tools" desde Android Studio → SDK Manager → SDK Tools.' }
    Titulo 'Instalando componentes del SDK que faltan'
    $env:JAVA_HOME = $ctx.Java.Home
    if ($AceptarLicencias) {
        Info 'Aceptando licencias de Android SDK (porque lo pediste con -AceptarLicencias)…'
        $null = Invoke-Nativo -Exe $ctx.Sdkmanager -Argumentos @("--sdk_root=$($ctx.Sdk)", '--licenses') -Entrada (1..60 | ForEach-Object { 'y' })
    }
    $args2 = @("--sdk_root=$($ctx.Sdk)") + $faltan
    $r = Invoke-Nativo -Exe $ctx.Sdkmanager -Argumentos $args2 -Mostrar
    if ($r.Codigo -ne 0) { Detener 'sdkmanager falló (¿licencias sin aceptar? usa -AceptarLicencias).' }
}

# ---------------------------------------------------------------- Recursos con revisión fija

function Sincronizar-Repo([string]$url, [string]$sha, [string]$dest, [bool]$submodulos) {
    $git = Buscar-Comando 'git'
    if ((Test-Path -LiteralPath (Join-Path $dest '.git')) -and -not $ForzarRecursos) {
        $r = Invoke-Nativo -Exe $git -Argumentos @('-C', $dest, 'rev-parse', 'HEAD')
        $st = Invoke-Nativo -Exe $git -Argumentos @('-C', $dest, 'status', '--porcelain')
        if ($r.Codigo -eq 0 -and $r.Salida.Trim() -eq $sha -and [string]::IsNullOrWhiteSpace($st.Salida)) { Info "ya está en $($sha.Substring(0,10)): $dest"; return }
    }
    if (Test-Path -LiteralPath $dest) { Remove-Item -Recurse -Force -LiteralPath $dest }
    New-Item -ItemType Directory -Force -Path $dest | Out-Null
    foreach ($a in @(@('init', '-q'), @('remote', 'add', 'origin', $url), @('fetch', '-q', '--depth', '1', 'origin', $sha), @('checkout', '-q', '--force', 'FETCH_HEAD'))) {
        $x = Invoke-Nativo -Exe $git -Argumentos (@('-C', $dest) + $a)
        if ($x.Codigo -ne 0) { Detener "git $($a -join ' ') falló en ${dest}: $($x.Error)" }
    }
    if ($submodulos) {
        $x = Invoke-Nativo -Exe $git -Argumentos @('-C', $dest, 'submodule', 'update', '--init', '--recursive', '--depth', '1', '-q') -Mostrar
        if ($x.Codigo -ne 0) { Detener 'No pude descargar los submódulos de projectM.' }
    }
    $got = (Invoke-Nativo -Exe $git -Argumentos @('-C', $dest, 'rev-parse', 'HEAD')).Salida.Trim()
    if ($got -ne $sha) { Detener "$dest quedó en $got y se esperaba $sha" }
}

function Ruta-Larga([string]$p) { if ($EsWindows -and -not $p.StartsWith('\\?\')) { return '\\?\' + $p } else { return $p } }

function Paso-Recursos {
    Titulo 'Recursos externos en revisiones fijas (recursos.lock.json)'
    Sincronizar-Repo $Lock.projectm.repo $Lock.projectm.commit (Join-Path $Raiz 'app\src\main\cpp\projectm') $true
    Bien "projectM $($Lock.projectm.etiqueta) @ $($Lock.projectm.commit.Substring(0,10))"
    $cotc = Join-Path $Cache 'cotc'; $tex = Join-Path $Cache 'texturas'
    Sincronizar-Repo $Lock.presets_cotc.repo $Lock.presets_cotc.commit $cotc $false
    Sincronizar-Repo $Lock.texturas.repo $Lock.texturas.commit $tex $false

    foreach ($d in @('presets', 'textures', 'miwinamp', 'miwinamp_textures')) {
        $p = Join-Path $Assets $d; if (Test-Path -LiteralPath $p) { Remove-Item -Recurse -Force -LiteralPath $p }
    }
    foreach ($f in @('presets_index.txt', 'miwinamp_index.txt')) { $p = Join-Path $Assets $f; if (Test-Path -LiteralPath $p) { Remove-Item -Force -LiteralPath $p } }
    New-Item -ItemType Directory -Force -Path (Join-Path $Assets 'presets'), (Join-Path $Assets 'textures') | Out-Null

    Info 'Copiando presets (unos 9,800 archivos)…'
    $base = (Resolve-Path -LiteralPath $cotc).Path.TrimEnd('\', '/')
    $rel = New-Object System.Collections.Generic.List[string]
    $dirsHechos = New-Object 'System.Collections.Generic.HashSet[string]'
    Get-ChildItem -LiteralPath (Ruta-Larga $base) -Recurse -File -Filter '*.milk' | Where-Object { $_.FullName -notmatch '[\\/]\.git[\\/]' } | ForEach-Object {
        $r = $_.FullName.Replace('\\?\', '').Substring($base.Length).TrimStart('\', '/').Replace('\', '/')
        $rel.Add($r)
        $dst = Join-Path (Join-Path $Assets 'presets') $r.Replace('/', [IO.Path]::DirectorySeparatorChar)
        $dd = Split-Path -Parent $dst
        if ($dirsHechos.Add($dd)) { [void][IO.Directory]::CreateDirectory((Ruta-Larga $dd)) }
        [IO.File]::Copy((Ruta-Larga $_.FullName.Replace('\\?\', '')), (Ruta-Larga $dst), $true)
    }
    Get-ChildItem -LiteralPath (Join-Path $tex 'textures') -File | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $Assets 'textures') -Force }

    # Índice: mismas líneas y mismo orden (bytes) que `find presets -name '*.milk' | LC_ALL=C sort`
    $lineas = @($rel | ForEach-Object { 'presets/' + $_ })
    [Array]::Sort($lineas, [StringComparer]::Ordinal)
    $texto = ($lineas -join "`n") + "`n"
    $idx = Join-Path $Assets 'presets_index.txt'
    [IO.File]::WriteAllText($idx, $texto, (New-Object System.Text.UTF8Encoding($false)))
    $huella = (Get-FileHash -Algorithm SHA256 -LiteralPath $idx).Hash.ToLower()
    $nPres = $lineas.Count
    $nTex = @(Get-ChildItem -LiteralPath (Join-Path $Assets 'textures') -File).Count
    if ($nPres -ne [int]$Lock.presets_cotc.presets_esperados) { Detener "Presets: $nPres, se esperaban $($Lock.presets_cotc.presets_esperados)." }
    if ($nTex -ne [int]$Lock.texturas.archivos_esperados) { Detener "Texturas: $nTex, se esperaban $($Lock.texturas.archivos_esperados)." }
    if ($huella -ne $Lock.presets_cotc.indice_sha256) { Detener "La huella del índice de presets no coincide (obtenida $huella). El contenido no es idéntico al de la compilación 54." }
    Bien "Cream of the Crop: $nPres presets · texturas: $nTex · huella del índice idéntica a la fijada"

    $mi = Join-Path $Raiz 'mi-winamp'
    if (Test-Path -LiteralPath $mi) {
        $dm = Join-Path $Assets 'miwinamp'; $dt = Join-Path $Assets 'miwinamp_textures'
        New-Item -ItemType Directory -Force -Path $dm, $dt | Out-Null
        Get-ChildItem -LiteralPath $mi -Recurse -File | ForEach-Object {
            $ext = $_.Extension.ToLower()
            if ($ext -eq '.milk') { Copy-Item -LiteralPath $_.FullName -Destination $dm -Force }
            elseif (@('.jpg', '.jpeg', '.png', '.tga', '.bmp', '.dds') -contains $ext) { Copy-Item -LiteralPath $_.FullName -Destination $dt -Force }
        }
        $mm = @(Get-ChildItem -LiteralPath $dm -File -Filter '*.milk' | ForEach-Object { 'miwinamp/' + $_.Name })
        [Array]::Sort($mm, [StringComparer]::Ordinal)
        [IO.File]::WriteAllText((Join-Path $Assets 'miwinamp_index.txt'), (($mm -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
        Bien "Mi Winamp: $($mm.Count) presets"
    }
    $Resumen.pasos.recursos = [ordered]@{ presets = $nPres; texturas = $nTex; indice_sha256 = $huella; projectm = $Lock.projectm.commit; cotc = $Lock.presets_cotc.commit; texturas_commit = $Lock.texturas.commit }
}

# ---------------------------------------------------------------- Gradle

function Preparar-Entorno($ctx) {
    $env:JAVA_HOME = $ctx.Java.Home
    $env:ANDROID_HOME = $ctx.Sdk
    $env:ANDROID_SDK_ROOT = $ctx.Sdk
    $sdkProp = $ctx.Sdk.Replace('\', '/')
    [IO.File]::WriteAllText((Join-Path $Raiz 'local.properties'), "sdk.dir=$sdkProp`n", (New-Object System.Text.UTF8Encoding($false)))
    # Número de compilación: debe SUBIR respecto a lo instalado en el celular (hoy: 54) o Android rechaza la instalación.
    $f = Join-Path $Cache 'ultimo-numero.txt'
    if ($NumeroCompilacion -le 0) {
        $ult = 54
        if (Test-Path -LiteralPath $f) { $ult = [int](Get-Content -LiteralPath $f -TotalCount 1) }
        $script:Numero = $ult + 1
    } else { $script:Numero = $NumeroCompilacion }
    $env:KOSMOFONIC_VERSION_CODE = [string]$script:Numero
    # Firma de producción (OPCIONAL, solo variante Release): la llave vive FUERA del repositorio y las
    # contraseñas se piden aquí; solo existen en las variables de entorno de este proceso y se borran al terminar.
    if ($LlaveProduccion) {
        if ($Variante -ne 'Release') { Detener '-LlaveProduccion solo se usa con -Variante Release.' }
        if (-not (Test-Path -LiteralPath $LlaveProduccion)) { Detener "No existe la llave: $LlaveProduccion" }
        if ((Resolve-Path -LiteralPath $LlaveProduccion).Path.StartsWith($Raiz, [StringComparison]::OrdinalIgnoreCase)) { Detener 'La llave está DENTRO del repositorio. Muévela fuera (nunca debe estar en Git).' }
        $alias = Read-Host 'Alias de la llave (el que usaste en crear-llave.ps1)'
        $s1 = Read-Host 'Contraseña del almacén de llaves' -AsSecureString
        $s2 = Read-Host 'Contraseña de la llave (Enter = la misma)' -AsSecureString
        function Plano($ss) { $b = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($ss); try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($b) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) } }
        $p1 = Plano $s1; $p2 = Plano $s2; if ([string]::IsNullOrEmpty($p2)) { $p2 = $p1 }
        $env:KOSMOFONIC_KEYSTORE = (Resolve-Path -LiteralPath $LlaveProduccion).Path
        $env:KOSMOFONIC_KEY_ALIAS = $alias; $env:KOSMOFONIC_KS_PASS = $p1; $env:KOSMOFONIC_KEY_PASS = $p2
        $script:FirmaProduccion = $true
        Aviso 'Se firmará con la llave de PRODUCCIÓN: este APK NO se instala sobre la app firmada con la llave anterior (hay que migrar con respaldo; ver docs/migracion-firma-y-datos.md).'
    }
}

function Gradle([object]$ctx, [string[]]$tareas, [switch]$ToleraFallo) {
    $a = @('--console=plain', '--stacktrace') + $tareas
    if ($Robolectric) { $a += '-Probolectric' }
    $r = Invoke-Nativo -Exe $ctx.GradleExe -Argumentos $a -Mostrar
    if ($r.Codigo -ne 0 -and -not $ToleraFallo) { Detener "Gradle falló (código $($r.Codigo)): $($tareas -join ' ')" }
    return $r.Codigo
}

function Paso-Pruebas($ctx) {
    Titulo 'Pruebas unitarias (JVM)'
    $cod = Gradle $ctx @('testReleaseUnitTest') -ToleraFallo
    $dir = Join-Path $Raiz 'app\build\test-results\testReleaseUnitTest'
    $t = 0; $f = 0; $e = 0; $s = 0
    if (Test-Path -LiteralPath $dir) {
        Get-ChildItem -LiteralPath $dir -Filter '*.xml' | ForEach-Object {
            $x = [xml](Get-Content -Raw -LiteralPath $_.FullName)
            $t += [int]$x.testsuite.tests; $f += [int]$x.testsuite.failures; $e += [int]$x.testsuite.errors; $s += [int]$x.testsuite.skipped
        }
    }
    $Resumen.pasos.pruebas = [ordered]@{ codigo = $cod; total = $t; fallos = $f; errores = $e; omitidas = $s; robolectric = [bool]$Robolectric }
    if ($cod -eq 0) { Bien "Pruebas: $t ejecutadas, $f fallos, $e errores, $s omitidas" } else { Falta "Pruebas con fallos: $t ejecutadas, $f fallos, $e errores"; Detener 'Las pruebas fallaron; no se continúa.' }
}

function Paso-Lint($ctx) {
    Titulo 'Lint con línea base'
    $base = Join-Path $Raiz 'app\lint-baseline.xml'
    if (-not (Test-Path -LiteralPath $base) -or $ActualizarLineaBaseLint) {
        if (Test-Path -LiteralPath $base) { Remove-Item -Force -LiteralPath $base }
        Info 'Creando la línea base (registra lo que ya existía en la compilación 54; no se arregla nada aún)…'
        $null = Gradle $ctx @('lintRelease') -ToleraFallo   # la primera vez termina "fallando" porque crea el archivo
        if (-not (Test-Path -LiteralPath $base)) { Detener 'Lint no generó app\lint-baseline.xml.' }
        Aviso 'Se creó app\lint-baseline.xml: revísalo y haz commit para fijarlo.'
    }
    $cod = Gradle $ctx @('lintRelease') -ToleraFallo
    $rep = Join-Path $Raiz 'app\build\reports\lint-results-release.xml'
    $cuenta = [ordered]@{}
    if (Test-Path -LiteralPath $rep) {
        $x = [xml](Get-Content -Raw -LiteralPath $rep)
        if ($x.issues -and ($x.issues | Get-Member -Name issue -ErrorAction SilentlyContinue)) {
            $x.issues.issue | Group-Object severity | ForEach-Object { $cuenta[$_.Name] = $_.Count }
        }
    }
    $Resumen.pasos.lint = [ordered]@{ codigo = $cod; nuevos_por_severidad = $cuenta; linea_base = (Test-Path -LiteralPath $base) }
    if ($cod -eq 0) { Bien 'Lint: sin problemas nuevos respecto a la línea base' } else { Falta 'Lint encontró problemas NUEVOS (ver app\build\reports\lint-results-release.html)'; Detener 'Lint falló.' }
}

function Verificar-16KB($ctx, [string]$apk) {
    $ndk = Join-Path $ctx.Sdk "ndk\$($Lock.herramientas.ndk)\toolchains\llvm\prebuilt"
    $rd = Get-ChildItem -LiteralPath $ndk -Recurse -Filter 'llvm-readelf*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $rd) { Aviso 'No encontré llvm-readelf; omito la verificación de 16 KB.'; return $null }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $tmp = Join-Path $Cache 'apk-libs'
    if (Test-Path -LiteralPath $tmp) { Remove-Item -Recurse -Force -LiteralPath $tmp }
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    $z = [IO.Compression.ZipFile]::OpenRead($apk)
    $res = [ordered]@{}
    try {
        foreach ($e in $z.Entries) {
            if ($e.FullName -like 'lib/*.so') {
                $dst = Join-Path $tmp ($e.FullName.Replace('/', '_'))
                [IO.Compression.ZipFileExtensions]::ExtractToFile($e, $dst, $true)
                $o = (Invoke-Nativo -Exe $rd.FullName -Argumentos @('-lW', $dst)).Salida
                $al = @($o -split "`n" | Where-Object { $_ -match '^\s*LOAD' } | ForEach-Object { ($_.Trim() -split '\s+')[-1] } | Sort-Object -Unique)
                $res[$e.FullName] = ($al -join ',')
            }
        }
    } finally { $z.Dispose() }
    $mal = @($res.Keys | Where-Object { $res[$_] -match '0x(1000|2000)(,|$)' })
    foreach ($k in $res.Keys) { Info "$k  LOAD align: $($res[$k])" }
    if ($mal.Count -gt 0) { Falta "Bibliotecas sin alinear a 16 KB: $($mal -join ', ')" } else { Bien 'Todas las bibliotecas nativas alineadas a 16 KB' }
    return $res
}

function Medir-Apk([string]$apk) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z = [IO.Compression.ZipFile]::OpenRead($apk)
    $cats = @{}
    try {
        foreach ($e in $z.Entries) {
            $n = $e.FullName
            if ($n.EndsWith('/')) { continue }
            $c = 'otros'
            if ($n.StartsWith('lib/')) { $c = 'bibliotecas_nativas' }
            elseif ($n.StartsWith('assets/skins_bundled/')) { $c = 'skins' }
            elseif ($n.StartsWith('assets/presets')) { $c = 'presets_cream_of_the_crop' }
            elseif ($n.StartsWith('assets/miwinamp')) { $c = 'presets_kosmofonic' }
            elseif ($n.StartsWith('assets/textures/')) { $c = 'texturas' }
            elseif ($n.StartsWith('assets/')) { $c = 'assets_otros' }
            elseif (($n -notmatch '/') -and $n.EndsWith('.dex')) { $c = 'codigo_dex' }
            elseif ($n.StartsWith('res/') -or $n -eq 'resources.arsc') { $c = 'recursos' }
            elseif ($n.StartsWith('META-INF/')) { $c = 'firma_y_metadatos' }
            if (-not $cats.ContainsKey($c)) { $cats[$c] = [ordered]@{ archivos = 0; comprimido_bytes = [long]0; original_bytes = [long]0 } }
            $cats[$c].archivos++; $cats[$c].comprimido_bytes += $e.CompressedLength; $cats[$c].original_bytes += $e.Length
        }
    } finally { $z.Dispose() }
    $orden = [ordered]@{}
    foreach ($k in ($cats.Keys | Sort-Object)) { $orden[$k] = $cats[$k] }
    return [ordered]@{ tipo = 'medido'; apk = (Split-Path -Leaf $apk); apk_bytes = (Get-Item -LiteralPath $apk).Length; categorias = $orden }
}

function Paso-Apk($ctx) {
    Titulo "APK $Variante (número de compilación $script:Numero)"
    $tarea = if ($Variante -eq 'Release') { 'assembleRelease' } else { 'assembleExperimental' }
    $null = Gradle $ctx @($tarea)
    $sub = $Variante.ToLower()
    $apk = Join-Path $Raiz "app\build\outputs\apk\$sub\app-$sub.apk"
    if (-not (Test-Path -LiteralPath $apk)) { Detener "No encontré el APK en $apk" }
    New-Item -ItemType Directory -Force -Path $Salidas | Out-Null
    $nombre = "Kosmofonic-local-$script:Numero-$sub.apk"
    $dest = Join-Path $Salidas $nombre
    Copy-Item -LiteralPath $apk -Destination $dest -Force
    $sha = (Get-FileHash -Algorithm SHA256 -LiteralPath $dest).Hash.ToLower()
    $al = Verificar-16KB $ctx $dest
    $tam = Medir-Apk $dest
    [IO.File]::WriteAllText((Join-Path $Salidas 'apk-tamano.json'), ($tam | ConvertTo-Json -Depth 6), (New-Object System.Text.UTF8Encoding($false)))
    foreach ($k in $tam.categorias.Keys) { Info ('{0,-28} {1,6} archivos {2,9:N2} MB' -f $k, $tam.categorias[$k].archivos, ($tam.categorias[$k].comprimido_bytes / 1MB)) }
    Bien ("APK: $dest  ({0:N1} MB)  SHA-256 $sha" -f ($tam.apk_bytes / 1MB))
    New-Item -ItemType Directory -Force -Path $Cache | Out-Null
    Set-Content -LiteralPath (Join-Path $Cache 'ultimo-numero.txt') -Value $script:Numero
    $Resumen.pasos.apk = [ordered]@{ archivo = $nombre; sha256 = $sha; bytes = $tam.apk_bytes; numero_compilacion = $script:Numero; alineacion_16kb = $al; tamano = $tam }
    if ($Variante -eq 'Release' -and $script:FirmaProduccion) { Aviso 'APK firmado con la llave de PRODUCCIÓN.' }
    elseif ($Variante -eq 'Release') { Aviso 'El APK Release usa la MISMA firma de hoy (la de depuración, ya pública): se instala encima de tu instalación actual.' }
    else { Info 'La variante Experimental se instala AL LADO de tu Kosmofonic actual (otro id: com.kosmofonic.app.exp). No toca tus datos.' }
}

# ---------------------------------------------------------------- Principal

Write-Host "Kosmofonic · compilación local · acción: $Accion" -ForegroundColor White
$ctx = Paso-Verificar
if ($Accion -eq 'Verificar') { Write-Host ""; Write-Host 'Solo verificación: no se cambió nada.'; return }
if (-not $ctx.Git) { Detener 'Falta git.' }
if (-not $ctx.Java) { Detener "Falta un JDK $($Lock.herramientas.jdk_minimo)+." }
if (-not $ctx.Sdk) { Detener 'Falta el Android SDK.' }
if (-not $ctx.Rutas.Habilitado -and -not $IgnorarRutasLargas) { Detener 'Activa las rutas largas de Windows (ver arriba) y reinicia; si no, la compilación fallará de forma confusa.' }
Paso-InstalarFaltantes $ctx

if ($CrearWrapper) {
    Titulo 'Creando el wrapper de Gradle'
    $g = Detectar-Gradle
    if (-not $g) { Instalar-Gradle; $g = Detectar-Gradle }
    $env:JAVA_HOME = $ctx.Java.Home
    $r = Invoke-Nativo -Exe $g.Exe -Argumentos @('wrapper', '--gradle-version', [string]$Lock.herramientas.gradle, '--distribution-type', 'bin') -Mostrar
    if ($r.Codigo -ne 0) { Detener 'No se pudo crear el wrapper.' }
    Bien 'Archivos creados: gradlew, gradlew.bat, gradle/wrapper/*. Revísalos y haz commit.'
}

$gr = Detectar-Gradle
if (-not $gr) { Instalar-Gradle; $gr = Detectar-Gradle }
$ctx.GradleExe = $gr.Exe

if ($Accion -in @('Recursos', 'Pruebas', 'Lint', 'Apk', 'Todo')) { Paso-Recursos }
if ($Accion -in @('Pruebas', 'Lint', 'Apk', 'Todo')) { Preparar-Entorno $ctx }
if ($Accion -in @('Pruebas', 'Todo')) { Paso-Pruebas $ctx }
if ($Accion -in @('Lint', 'Todo')) { Paso-Lint $ctx }
if ($Accion -in @('Apk', 'Todo')) { Paso-Apk $ctx }

Remove-Item Env:KOSMOFONIC_KS_PASS, Env:KOSMOFONIC_KEY_PASS, Env:KOSMOFONIC_KEYSTORE, Env:KOSMOFONIC_KEY_ALIAS -ErrorAction SilentlyContinue
$Resumen.fin = (Get-Date).ToString('o')
New-Item -ItemType Directory -Force -Path $Salidas | Out-Null
[IO.File]::WriteAllText((Join-Path $Salidas 'resumen-compilacion.json'), ($Resumen | ConvertTo-Json -Depth 8), (New-Object System.Text.UTF8Encoding($false)))
Write-Host ""
Write-Host "Listo. Resumen en salidas\resumen-compilacion.json" -ForegroundColor Green

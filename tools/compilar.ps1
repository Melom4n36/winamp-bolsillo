<#
.SYNOPSIS
  Compilación local reproducible de Kosmofonic (Windows PowerShell 5.1 o PowerShell 7).

.DESCRIPTION
  Detecta el JDK, el Android SDK/NDK/CMake y Gradle que YA tienes (los de Android Studio o los de otros
  proyectos como Quincena-MX) y los reutiliza; descarga projectM, presets y texturas en las revisiones EXACTAS
  de recursos.lock.json; ejecuta las pruebas y el lint DE LA VARIANTE que compilas; genera el APK y lo verifica
  (alineación de 16 KB, firma, tamaño). Usa la caché de Gradle (~\.gradle).

  Dos comandos bastan (desde la carpeta del proyecto):
      tools\comprobar.cmd        revisa tu equipo; no cambia nada
      tools\compilar.cmd         todo: recursos, pruebas, lint y APK experimental

  NUNCA cambia nada del sistema sin que lo autorices (instalar componentes del SDK te lo pregunta o lo pides
  con -InstalarFaltantes). NUNCA guarda llaves ni contraseñas. No toca main ni sube nada a GitHub.

  Códigos de salida: 0 = todo ejecutado y verificado · 3 = compiló pero hay verificaciones PENDIENTES
  (el resumen dice cuáles) · 1 = falló algo · 2 = faltan requisitos.

.PARAMETER Accion
  Verificar: solo revisa (con -InstalarFaltantes además instala lo que falte del SDK, tras revisar).
  Recursos | Pruebas | Lint | Apk | Todo.
.PARAMETER Variante
  Experimental (id .exp, se instala AL LADO de tu app) o Release (la estable; exige llave de producción
  o -PermitirFirmaDepuracion para una prueba local que NO se distribuye).
.EXAMPLE
  .\tools\compilar.ps1 -Accion Verificar
  .\tools\compilar.ps1
  .\tools\compilar.ps1 -InstalarEnCelular        # instala la experimental por USB (un celular físico)
  .\tools\compilar.ps1 -Variante Release -LlaveProduccion D:\llaves\kosmofonic.p12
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
    [switch]$SinPreguntas,
    [switch]$CrearWrapper,
    [switch]$ForzarRecursos,
    [switch]$IgnorarRutasLargas,
    [switch]$InstalarEnCelular,
    [switch]$PermitirFirmaDepuracion,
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
$Sub = $Variante.ToLower()                     # experimental | release
$script:FirmaProduccion = $false
$script:Numero = 0
$Verificaciones = New-Object System.Collections.ArrayList   # {nombre, estado: ejecutada|pendiente|fallo, detalle}
$Resumen = [ordered]@{ inicio = (Get-Date).ToString('o'); accion = $Accion; variante = $Variante; pasos = [ordered]@{} }

function Info([string]$m) { Write-Host "  $m" }
function Titulo([string]$m) { Write-Host ''; Write-Host "== $m" -ForegroundColor Cyan }
function Bien([string]$m) { Write-Host "  [OK]       $m" -ForegroundColor Green }
function Aviso([string]$m) { Write-Host "  [AVISO]    $m" -ForegroundColor Yellow }
function Falta([string]$m) { Write-Host "  [FALTA]    $m" -ForegroundColor Red }
function Pendiente([string]$m) { Write-Host "  [PENDIENTE] $m" -ForegroundColor Yellow }
function Detener([string]$m, [int]$codigo = 1) { Write-Host ''; Write-Host "  [ERROR] $m" -ForegroundColor Red; $script:CodigoSalida = $codigo; throw $m }
function Anotar([string]$nombre, [string]$estado, [string]$detalle) {
    [void]$Verificaciones.Add([ordered]@{ nombre = $nombre; estado = $estado; detalle = $detalle })
}

# ---------------------------------------------------------------- Ejecutar programas nativos

# Cita un argumento para la línea de comandos de Windows (reglas de CommandLineToArgvW).
function Citar-Arg([string]$a, [bool]$paraBat = $false) {
    if ($a -eq '') { return '""' }
    $patron = $(if ($paraBat) { '[\s";,=]' } else { '[\s"]' })   # en un .bat, ; , = separan argumentos (p. ej. "ndk;29.0.14206865")
    if ($a -notmatch $patron) { return $a }
    $x = $a -replace '(\\*)"', '$1$1\"'
    $x = $x -replace '(\\+)$', '$1$1'
    return '"' + $x + '"'
}

# Ejecuta un programa. Los .bat/.cmd (gradle.bat, sdkmanager.bat, gradlew.bat) NO se pueden lanzar directo con
# UseShellExecute=false: se pasan por cmd.exe (/d /s /c). -Mostrar: la salida va directo a la consola.
function Invoke-Nativo {
    param([string]$Exe, [string[]]$Argumentos = @(), [string]$Dir = $Raiz, [switch]$Mostrar, [string[]]$Entrada = @())
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.WorkingDirectory = $Dir
    $psi.UseShellExecute = $false
    if ($EsWindows -and ($Exe -match '\.(bat|cmd)$')) {
        foreach ($a in $Argumentos) {
            if ($a -match '[%^&|<>"]') { throw "Argumento no permitido para un .bat (caracter especial de cmd.exe): $a" }
        }
        $linea = '"' + $Exe + '"'
        foreach ($a in $Argumentos) { $linea += ' ' + (Citar-Arg $a $true) }
        $psi.FileName = $(if ($env:ComSpec) { $env:ComSpec } else { 'cmd.exe' })
        $psi.Arguments = '/d /s /c "' + $linea + '"'
    } else {
        $psi.FileName = $Exe
        $psi.Arguments = (($Argumentos | ForEach-Object { Citar-Arg $_ }) -join ' ')
    }
    if (-not $Mostrar) { $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true }
    if ($Entrada.Count -gt 0) { $psi.RedirectStandardInput = $true }
    try {
        $p = [System.Diagnostics.Process]::Start($psi)
    } catch {
        return [pscustomobject]@{ Codigo = -1; Salida = ''; Error = "No se pudo ejecutar $Exe : $($_.Exception.Message)"; Todo = '' }
    }
    $errTask = $null
    if (-not $Mostrar) { $errTask = $p.StandardError.ReadToEndAsync() }
    if ($Entrada.Count -gt 0) { foreach ($l in $Entrada) { try { $p.StandardInput.WriteLine($l) } catch { } }; try { $p.StandardInput.Close() } catch { } }
    $out = ''
    if (-not $Mostrar) { $out = $p.StandardOutput.ReadToEnd() }
    $p.WaitForExit()
    $err = ''
    if ($errTask) { $err = $errTask.Result }
    return [pscustomobject]@{ Codigo = $p.ExitCode; Salida = $out; Error = $err; Todo = ($out + "`n" + $err) }
}

function Buscar-Comando([string]$nombre) {
    $c = Get-Command $nombre -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($c -and $c.Source) { return $c.Source }
    return $null
}

function Preguntar-SI([string]$mensaje) {
    if ($SinPreguntas) { return $false }
    try {
        if (-not [Environment]::UserInteractive) { return $false }
        Write-Host ''; Write-Host $mensaje -ForegroundColor Yellow
        $r = Read-Host 'Escribe SI para continuar (Enter = no)'
        return ($r.Trim().ToLower() -eq 'si')
    } catch { return $false }
}

# ---------------------------------------------------------------- Detección (reutiliza lo que ya tienes)

function Detectar-Java {
    $cands = New-Object System.Collections.ArrayList
    $exe = $(if ($EsWindows) { 'java.exe' } else { 'java' })
    if ($env:JAVA_HOME) { [void]$cands.Add((Join-Path (Join-Path $env:JAVA_HOME 'bin') $exe)) }
    $j = Buscar-Comando 'java'; if ($j) { [void]$cands.Add($j) }
    if ($EsWindows) {
        $patrones = @(
            "$env:ProgramFiles\Android\Android Studio\jbr", "$env:ProgramFiles\Android\Android Studio1\jbr",
            "$env:ProgramFiles\Eclipse Adoptium\jdk-*", "$env:ProgramFiles\Java\jdk-*", "$env:ProgramFiles\Microsoft\jdk-*",
            "$env:ProgramFiles\Zulu\zulu-*", "$env:USERPROFILE\.jdks\*", "$env:USERPROFILE\.gradle\jdks\*",
            "$env:LOCALAPPDATA\Programs\Eclipse Adoptium\jdk-*"
        )
        foreach ($patron in $patrones) {
            Get-ChildItem -Path $patron -Directory -ErrorAction SilentlyContinue | ForEach-Object { [void]$cands.Add((Join-Path (Join-Path $_.FullName 'bin') $exe)) }
        }
    }
    $validos = New-Object System.Collections.ArrayList
    $vistos = @{}
    foreach ($c in $cands) {
        if (-not (Test-Path -LiteralPath $c)) { continue }
        $home2 = Split-Path -Parent (Split-Path -Parent $c)
        if ($vistos.ContainsKey($home2)) { continue }
        $vistos[$home2] = $true
        $javac = Join-Path (Join-Path $home2 'bin') $(if ($EsWindows) { 'javac.exe' } else { 'javac' })
        if (-not (Test-Path -LiteralPath $javac)) { continue }     # un JRE no sirve: hace falta el JDK
        $r = Invoke-Nativo -Exe $c -Argumentos @('-version')
        if ($r.Todo -match 'version "(\d+)(\.(\d+))?') {
            $mayor = [int]$Matches[1]
            if ($mayor -eq 1 -and $Matches[3]) { $mayor = [int]$Matches[3] }
            if ($mayor -ge [int]$Lock.herramientas.jdk_minimo -and $mayor -le 24) {
                [void]$validos.Add([pscustomobject]@{ Exe = $c; Mayor = $mayor; Home = $home2 })
            }
        }
    }
    if ($validos.Count -eq 0) { return $null }
    # Preferencia: 21 (el que ya usas), luego 17, luego el resto.
    foreach ($pref in @(21, 17)) { $m = $validos | Where-Object { $_.Mayor -eq $pref } | Select-Object -First 1; if ($m) { return $m } }
    return ($validos | Sort-Object Mayor | Select-Object -First 1)
}

function Detectar-Sdk {
    $c = New-Object System.Collections.ArrayList
    [void]$c.Add($env:ANDROID_HOME); [void]$c.Add($env:ANDROID_SDK_ROOT)
    $lp = Join-Path $Raiz 'local.properties'
    if (Test-Path -LiteralPath $lp) {
        $l = Get-Content -LiteralPath $lp | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($l) { [void]$c.Add((($l -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':')) }
    }
    if ($env:LOCALAPPDATA) { [void]$c.Add((Join-Path $env:LOCALAPPDATA 'Android\Sdk')) }
    if ($env:HOME) { [void]$c.Add((Join-Path $env:HOME 'Android/Sdk')) }
    foreach ($d in $c) { if ($d -and (Test-Path -LiteralPath $d)) { return (Resolve-Path -LiteralPath $d).Path } }
    return $null
}

function Detectar-Sdkmanager([string]$sdk) {
    if (-not $sdk) { return $null }
    foreach ($rel in @('cmdline-tools\latest\bin\sdkmanager.bat', 'cmdline-tools\latest\bin\sdkmanager', 'tools\bin\sdkmanager.bat')) {
        $p = Join-Path $sdk $rel
        if (Test-Path -LiteralPath $p) { return $p }
    }
    $d = Join-Path $sdk 'cmdline-tools'
    if (Test-Path -LiteralPath $d) {
        $m = Get-ChildItem -LiteralPath $d -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | ForEach-Object {
            $b = Join-Path $_.FullName 'bin\sdkmanager.bat'; if (Test-Path -LiteralPath $b) { $b }
        } | Select-Object -First 1
        if ($m) { return $m }
    }
    return $null
}

# Versión más nueva de build-tools de la plataforma pedida (36.x); de ahí salen apksigner y zipalign.
function Detectar-BuildTools([string]$sdk) {
    if (-not $sdk) { return $null }
    $b = Join-Path $sdk 'build-tools'
    if (-not (Test-Path -LiteralPath $b)) { return $null }
    $pl = [string]$Lock.herramientas.plataforma_android
    return (Get-ChildItem -LiteralPath $b -Directory | Where-Object { $_.Name -like "$pl.*" } | Sort-Object { [version]($_.Name -replace '[^\d\.].*$', '') } -Descending | Select-Object -First 1)
}

function Estado-Componentes([string]$sdk) {
    $ndk = [string]$Lock.herramientas.ndk
    $cm = [string]$Lock.herramientas.cmake
    $pl = [string]$Lock.herramientas.plataforma_android
    $bt = Detectar-BuildTools $sdk
    return [ordered]@{
        "ndk;$ndk"              = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "ndk\$ndk\source.properties")))
        "cmake;$cm"             = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "cmake\$cm")))
        "platforms;android-$pl" = [bool]($sdk -and (Test-Path -LiteralPath (Join-Path $sdk "platforms\android-$pl")))
        "build-tools;$pl.0.0"   = [bool]$bt
    }
}

function Version-Gradle([string]$texto) {
    if ($texto -match 'gradle-(\d+)\.(\d+)(?:\.(\d+))?') { return @([int]$Matches[1], [int]$Matches[2]) }
    return $null
}

function Gradle-Compatible($v) {
    if (-not $v) { return $false }
    $minimo = [int](([string]$Lock.herramientas.gradle).Split('.')[1])
    $maximo = [int]$Lock.herramientas.gradle_maximo_8
    return ($v[0] -eq 8 -and $v[1] -ge $minimo -and $v[1] -le $maximo)
}

# Orden: wrapper del repo → gradle del PATH → un Gradle ya descargado por OTRO proyecto (~\.gradle\wrapper\dists)
# → el de ~\.kosmofonic. Solo si no hay ninguno compatible se descarga (una vez, con SHA-256).
function Detectar-Gradle {
    $w = Join-Path $Raiz $(if ($EsWindows) { 'gradlew.bat' } else { 'gradlew' })
    if (Test-Path -LiteralPath $w) { return [pscustomobject]@{ Exe = $w; Origen = 'wrapper del repo'; Version = 'según gradle-wrapper.properties' } }
    $g = Buscar-Comando 'gradle'
    if ($g) {
        $r = Invoke-Nativo -Exe $g -Argumentos @('--version')
        if ($r.Todo -match 'Gradle (\d+)\.(\d+)') {
            if (Gradle-Compatible @([int]$Matches[1], [int]$Matches[2])) { return [pscustomobject]@{ Exe = $g; Origen = 'gradle del PATH'; Version = "$($Matches[1]).$($Matches[2])" } }
        }
    }
    $bin = $(if ($EsWindows) { 'bin\gradle.bat' } else { 'bin/gradle' })
    $homeDir = $(if ($env:USERPROFILE) { $env:USERPROFILE } else { $env:HOME })
    $dists = Join-Path $homeDir '.gradle\wrapper\dists'
    if (Test-Path -LiteralPath $dists) {
        $hallado = Get-ChildItem -LiteralPath $dists -Directory -Filter 'gradle-8.*-bin' -ErrorAction SilentlyContinue | ForEach-Object {
            $v = Version-Gradle $_.Name
            if (Gradle-Compatible $v) {
                Get-ChildItem -LiteralPath $_.FullName -Directory -ErrorAction SilentlyContinue | ForEach-Object {
                    Get-ChildItem -LiteralPath $_.FullName -Directory -Filter 'gradle-*' -ErrorAction SilentlyContinue | ForEach-Object {
                        $e = Join-Path $_.FullName $bin
                        if (Test-Path -LiteralPath $e) { [pscustomobject]@{ Exe = $e; V = (Version-Gradle $_.Name) } }
                    }
                }
            }
        } | Sort-Object { $_.V[1] } -Descending | Select-Object -First 1
        if ($hallado) { return [pscustomobject]@{ Exe = $hallado.Exe; Origen = 'ya descargado por otro proyecto (~\.gradle\wrapper\dists)'; Version = "$($hallado.V[0]).$($hallado.V[1])" } }
    }
    $vOk = [string]$Lock.herramientas.gradle
    $dir = Join-Path $homeDir ".kosmofonic\gradle-$vOk"
    $exe = Join-Path $dir $(if ($EsWindows) { "gradle-$vOk\bin\gradle.bat" } else { "gradle-$vOk/bin/gradle" })
    if (Test-Path -LiteralPath $exe) { return [pscustomobject]@{ Exe = $exe; Origen = 'caché de Kosmofonic'; Version = $vOk } }
    return $null
}

function Instalar-Gradle {
    $v = [string]$Lock.herramientas.gradle
    $homeDir = $(if ($env:USERPROFILE) { $env:USERPROFILE } else { $env:HOME })
    $dir = Join-Path $homeDir ".kosmofonic\gradle-$v"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $zip = Join-Path $dir "gradle-$v-bin.zip"
    $url = "https://services.gradle.org/distributions/gradle-$v-bin.zip"
    Info "No encontré un Gradle $v+ ya instalado. Descargando Gradle $v (una sola vez, ~130 MB)…"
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

# ---------------------------------------------------------------- Verificar / instalar faltantes

function Paso-Verificar {
    Titulo 'Revisión de tu equipo'
    $r = [ordered]@{}
    $criticos = New-Object System.Collections.ArrayList
    $git = Buscar-Comando 'git'
    if ($git) { Bien "git: $git" } else { Falta 'git no está instalado (https://git-scm.com)'; [void]$criticos.Add('git') }
    $r.git = [bool]$git

    $java = Detectar-Java
    if ($java) { Bien "JDK $($java.Mayor): $($java.Home)" } else { Falta "No encontré un JDK $($Lock.herramientas.jdk_minimo)–24 (con javac). Android Studio trae uno (carpeta jbr)."; [void]$criticos.Add('jdk') }
    $r.jdk = $(if ($java) { $java.Mayor } else { $null })

    $sdk = Detectar-Sdk
    if ($sdk) { Bien "Android SDK: $sdk" } else { Falta 'No encontré el Android SDK (Android Studio → SDK Manager, o define ANDROID_HOME).'; [void]$criticos.Add('sdk') }
    $r.sdk = $sdk
    $sm = Detectar-Sdkmanager $sdk
    if ($sm) { Bien "sdkmanager: $sm" } elseif ($sdk) { Aviso 'Falta "Android SDK Command-line Tools" (Android Studio → SDK Manager → SDK Tools). Sin eso no puedo instalar NDK/CMake por ti.' }

    $comp = Estado-Componentes $sdk
    $faltan = New-Object System.Collections.ArrayList
    foreach ($k in $comp.Keys) {
        if ($comp[$k]) { Bien $k } else { Falta "$k"; [void]$faltan.Add($k) }
    }
    if ($faltan.Count -gt 0) { [void]$criticos.Add('componentes_sdk') }
    $r.componentes = $comp

    $gr = Detectar-Gradle
    if ($gr) { Bien "Gradle $($gr.Version): $($gr.Origen)" } else { Aviso "No hay un Gradle $($Lock.herramientas.gradle)+ ya instalado: se descargará UNA vez a ~\.kosmofonic (verificado con SHA-256)." }
    $r.gradle = $(if ($gr) { $gr.Origen } else { $null })

    $rl = Rutas-Largas
    if ($rl.Habilitado) { Bien 'Rutas largas de Windows habilitadas' }
    else {
        Falta 'Rutas largas de Windows DESACTIVADAS. Kosmofonic trae presets con nombres de ~180 caracteres.'
        Info '   Actívalas (PowerShell como administrador) y reinicia:'
        Info '   New-ItemProperty -Path HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem -Name LongPathsEnabled -Value 1 -PropertyType DWORD -Force'
        [void]$criticos.Add('rutas_largas')
    }
    if ($rl.LargoRaiz -gt 30) { Aviso "La carpeta del proyecto es larga ($($rl.LargoRaiz) caracteres). Mejor en algo corto como C:\k\kos." }
    $r.rutas_largas = $rl.Habilitado

    $libre = $null
    try { $libre = [math]::Round((Get-PSDrive -Name $Raiz.Substring(0, 1)).Free / 1GB, 1) } catch { }
    if ($libre -ne $null) { if ($libre -lt 15) { Aviso "Espacio libre: $libre GB (se recomiendan 15 GB)" } else { Bien "Espacio libre: $libre GB" } }
    $r.espacio_libre_gb = $libre
    $Resumen.pasos.verificar = $r
    return @{ Java = $java; Sdk = $sdk; Sdkmanager = $sm; Gradle = $gr; Componentes = $comp; Faltan = @($faltan); Git = $git; Rutas = $rl; Criticos = @($criticos); GradleExe = $null }
}

# Instala lo que falta del SDK, solo con tu autorización: -InstalarFaltantes, o escribiendo SI cuando se pregunta.
function Paso-InstalarFaltantes($ctx) {
    $faltan = @($ctx.Faltan)
    if ($faltan.Count -eq 0) { return }
    if (-not $ctx.Sdkmanager) { Detener 'Faltan componentes del SDK y no hay sdkmanager. Instala "Android SDK Command-line Tools" desde Android Studio → SDK Manager → SDK Tools y vuelve a ejecutar.' 2 }
    $consiente = [bool]$InstalarFaltantes
    $aceptaLic = [bool]$AceptarLicencias
    if (-not $consiente) {
        $consiente = Preguntar-SI ("Faltan componentes del Android SDK:`n    " + ($faltan -join "`n    ") + "`n  Se instalan con sdkmanager (unos 2–3 GB). Escribir SI autoriza la instalación Y acepta las licencias de Android SDK.")
        if ($consiente) { $aceptaLic = $true }
    }
    if (-not $consiente) {
        Detener ("Faltan componentes del SDK: $($faltan -join ', '). Para instalarlos (reutilizando tu SDK actual): " +
            "tools\comprobar.cmd -InstalarFaltantes   (añade -AceptarLicencias si ya las leíste y las aceptas).") 2
    }
    Titulo 'Instalando componentes del SDK que faltan'
    $env:JAVA_HOME = $ctx.Java.Home
    if ($aceptaLic) {
        Info 'Aceptando licencias de Android SDK (lo autorizaste)…'
        $null = Invoke-Nativo -Exe $ctx.Sdkmanager -Argumentos @("--sdk_root=$($ctx.Sdk)", '--licenses') -Entrada (1..60 | ForEach-Object { 'y' })
    }
    $r = Invoke-Nativo -Exe $ctx.Sdkmanager -Argumentos (@("--sdk_root=$($ctx.Sdk)") + $faltan) -Mostrar
    if ($r.Codigo -ne 0) { Detener 'sdkmanager falló (¿licencias sin aceptar? usa -AceptarLicencias; ¿carpeta del SDK sin permiso de escritura?).' }
    $ctx.Componentes = Estado-Componentes $ctx.Sdk
    $quedan = @($ctx.Componentes.Keys | Where-Object { -not $ctx.Componentes[$_] })
    if ($quedan.Count -gt 0) { Detener "Siguen faltando: $($quedan -join ', ')" }
    $ctx.Faltan = @()
    Bien 'Componentes del SDK instalados'
}

# ---------------------------------------------------------------- Recursos con revisión fija

function Git-Seguro([string[]]$a) {
    $git = Buscar-Comando 'git'
    return (Invoke-Nativo -Exe $git -Argumentos (@('-c', 'core.longpaths=true') + $a))
}

function Sincronizar-Repo([string]$url, [string]$sha, [string]$dest, [bool]$submodulos) {
    if ((Test-Path -LiteralPath (Join-Path $dest '.git')) -and -not $ForzarRecursos) {
        $r = Git-Seguro @('-C', $dest, 'rev-parse', 'HEAD')
        $st = Git-Seguro @('-C', $dest, 'status', '--porcelain')
        if ($r.Codigo -eq 0 -and $r.Salida.Trim() -eq $sha -and [string]::IsNullOrWhiteSpace($st.Salida)) { Info "ya está en $($sha.Substring(0,10)): $dest"; return }
    }
    if (Test-Path -LiteralPath $dest) { Remove-Item -Recurse -Force -LiteralPath $dest }
    New-Item -ItemType Directory -Force -Path $dest | Out-Null
    foreach ($a in @(@('init', '-q'), @('remote', 'add', 'origin', $url), @('fetch', '-q', '--depth', '1', 'origin', $sha), @('checkout', '-q', '--force', 'FETCH_HEAD'))) {
        $x = Git-Seguro (@('-C', $dest) + $a)
        if ($x.Codigo -ne 0) { Detener "git $($a -join ' ') falló en ${dest}: $($x.Error)" }
    }
    if ($submodulos) {
        $x = Invoke-Nativo -Exe (Buscar-Comando 'git') -Argumentos @('-c', 'core.longpaths=true', '-C', $dest, 'submodule', 'update', '--init', '--recursive', '--depth', '1', '-q') -Mostrar
        if ($x.Codigo -ne 0) { Detener 'No pude descargar los submódulos de projectM.' }
    }
    $got = (Git-Seguro @('-C', $dest, 'rev-parse', 'HEAD')).Salida.Trim()
    if ($got -ne $sha) { Detener "$dest quedó en $got y se esperaba $sha" }
}

function Ruta-Larga([string]$p) { if ($EsWindows -and -not $p.StartsWith('\\?\')) { return '\\?\' + $p } else { return $p } }

# ¿Los assets generados ya son exactamente los fijados? (evita borrar y copiar 9,800 archivos cada vez)
function Recursos-Al-Dia {
    if ($ForzarRecursos) { return $false }
    $idx = Join-Path $Assets 'presets_index.txt'
    $dp = Join-Path $Assets 'presets'; $dt = Join-Path $Assets 'textures'
    if (-not ((Test-Path -LiteralPath $idx) -and (Test-Path -LiteralPath $dp) -and (Test-Path -LiteralPath $dt))) { return $false }
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $idx).Hash.ToLower() -ne $Lock.presets_cotc.indice_sha256) { return $false }
    $n = @([IO.Directory]::EnumerateFiles((Ruta-Larga $dp), '*.milk', [IO.SearchOption]::AllDirectories)).Count
    if ($n -ne [int]$Lock.presets_cotc.presets_esperados) { return $false }
    $nt = @([IO.Directory]::EnumerateFiles((Ruta-Larga $dt))).Count
    return ($nt -eq [int]$Lock.texturas.archivos_esperados)
}

function Paso-Recursos {
    Titulo 'Recursos externos en revisiones fijas (recursos.lock.json)'
    Sincronizar-Repo $Lock.projectm.repo $Lock.projectm.commit (Join-Path $Raiz 'app\src\main\cpp\projectm') $true
    Bien "projectM $($Lock.projectm.etiqueta) @ $($Lock.projectm.commit.Substring(0,10))"
    if (Recursos-Al-Dia) {
        Bien "Presets y texturas ya están en su sitio y coinciden con lo fijado ($($Lock.presets_cotc.presets_esperados) presets · $($Lock.texturas.archivos_esperados) texturas): no se descarga ni copia nada"
        $Resumen.pasos.recursos = [ordered]@{ reutilizados = $true; indice_sha256 = $Lock.presets_cotc.indice_sha256 }
        Paso-MiWinamp
        return
    }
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
    $Resumen.pasos.recursos = [ordered]@{ presets = $nPres; texturas = $nTex; indice_sha256 = $huella; projectm = $Lock.projectm.commit; cotc = $Lock.presets_cotc.commit; texturas_commit = $Lock.texturas.commit }
    Paso-MiWinamp
}

function Paso-MiWinamp {
    $mi = Join-Path $Raiz 'mi-winamp'
    if (-not (Test-Path -LiteralPath $mi)) { return }
    $dm = Join-Path $Assets 'miwinamp'; $dt = Join-Path $Assets 'miwinamp_textures'
    if (Test-Path -LiteralPath $dm) { Remove-Item -Recurse -Force -LiteralPath $dm }
    if (Test-Path -LiteralPath $dt) { Remove-Item -Recurse -Force -LiteralPath $dt }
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

# ---------------------------------------------------------------- Entorno y Gradle

function Preparar-Entorno($ctx) {
    $env:JAVA_HOME = $ctx.Java.Home
    $env:ANDROID_HOME = $ctx.Sdk
    $env:ANDROID_SDK_ROOT = $ctx.Sdk
    # local.properties: solo se escribe si no existe o apunta a otro SDK; se conservan las demás líneas.
    $lp = Join-Path $Raiz 'local.properties'
    # Formato exacto de Android Studio: C\:\\Users\\... (sin escapar, lint marca PropertyEscape como error)
    $sdkProp = $ctx.Sdk.Replace('\', '\\').Replace(':', '\:')
    $lineas = @()
    if (Test-Path -LiteralPath $lp) { $lineas = @(Get-Content -LiteralPath $lp) }
    $otras = @($lineas | Where-Object { $_ -notmatch '^sdk\.dir=' })
    $actual = $lineas | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if ($actual -ne "sdk.dir=$sdkProp") {
        [IO.File]::WriteAllText($lp, ((@("sdk.dir=$sdkProp") + $otras) -join "`n") + "`n", (New-Object System.Text.UTF8Encoding($false)))
    }
    # Número de compilación: debe SUBIR respecto a lo instalado en el celular (hoy: 54) o Android rechaza la instalación.
    $f = Join-Path $Cache 'ultimo-numero.txt'
    if ($NumeroCompilacion -le 0) {
        $ult = 54
        if (Test-Path -LiteralPath $f) { $ult = [int](Get-Content -LiteralPath $f -TotalCount 1) }
        $script:Numero = $ult + 1
    } else { $script:Numero = $NumeroCompilacion }
    $env:KOSMOFONIC_VERSION_CODE = [string]$script:Numero

    # La variante estable no se firma con la llave de depuración (pública) a menos que lo pidas para una prueba local.
    if ($Variante -eq 'Release') {
        if ($LlaveProduccion) {
            if (-not (Test-Path -LiteralPath $LlaveProduccion)) { Detener "No existe la llave: $LlaveProduccion" }
            $rutaLlave = (Resolve-Path -LiteralPath $LlaveProduccion).Path
            if ($rutaLlave.StartsWith($Raiz, [StringComparison]::OrdinalIgnoreCase)) { Detener 'La llave está DENTRO del repositorio. Muévela fuera (nunca debe estar en Git).' }
            $alias = Read-Host 'Alias de la llave (el de crear-llave.ps1)'
            $s1 = Read-Host 'Contraseña del almacén de llaves' -AsSecureString
            $s2 = Read-Host 'Contraseña de la llave (Enter = la misma)' -AsSecureString
            $p1 = Plano $s1; $p2 = Plano $s2; if ([string]::IsNullOrEmpty($p2)) { $p2 = $p1 }
            $env:KOSMOFONIC_KEYSTORE = $rutaLlave
            $env:KOSMOFONIC_KEY_ALIAS = $alias; $env:KOSMOFONIC_KS_PASS = $p1; $env:KOSMOFONIC_KEY_PASS = $p2
            $script:FirmaProduccion = $true
            Aviso 'Se firmará con la llave de PRODUCCIÓN: este APK NO se instala sobre la app firmada con la llave anterior (hay que migrar con respaldo; ver docs/migracion-firma-y-datos.md).'
        } elseif ($PermitirFirmaDepuracion) {
            Aviso 'Variante Release con la llave de DEPURACIÓN (pública), solo para una prueba local. El APK se nombra NO-DISTRIBUIR. No lo compartas ni lo publiques.'
        } else {
            Detener ('La versión estable (Release) no se compila con la llave de depuración, que es pública. Opciones: ' +
                '-LlaveProduccion <ruta de tu .p12> (la creas con tools\crear-llave.ps1, solo cuando autorices la migración), ' +
                'o -PermitirFirmaDepuracion para una prueba local que NO se distribuye. La variante Experimental no tiene esta restricción.') 2
        }
    } elseif ($LlaveProduccion) {
        Detener '-LlaveProduccion solo se usa con -Variante Release.' 2
    }
}

function Plano($ss) {
    $b = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($ss)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($b) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) }
}

function Gradle([object]$ctx, [string[]]$tareas, [switch]$ToleraFallo) {
    $a = @('--console=plain', '--stacktrace') + $tareas
    if ($Robolectric) { $a += '-Probolectric' }
    if ($Variante -eq 'Release' -and -not $script:FirmaProduccion -and $PermitirFirmaDepuracion) { $a += '-PfirmaDepuracionSoloPruebaLocal=1' }
    $r = Invoke-Nativo -Exe $ctx.GradleExe -Argumentos $a -Mostrar
    if ($r.Codigo -ne 0 -and -not $ToleraFallo) { Detener "Gradle falló (código $($r.Codigo)): $($tareas -join ' ')" }
    return $r.Codigo
}

# ---------------------------------------------------------------- Pruebas

function Paso-Pruebas($ctx) {
    Titulo "Pruebas unitarias (JVM) de la variante $Variante"
    $tarea = "test$($Variante)UnitTest"
    $dir = Join-Path $Raiz "app\build\test-results\$tarea"
    if (Test-Path -LiteralPath $dir) { Remove-Item -Recurse -Force -LiteralPath $dir }   # nada de resultados viejos
    $t0 = (Get-Date).AddSeconds(-2)
    $cod = Gradle $ctx @($tarea, '--rerun') -ToleraFallo      # --rerun: ejecutar de verdad, sin caché ni "al día"

    $vistas = @{}
    $problemas = New-Object System.Collections.ArrayList
    if (Test-Path -LiteralPath $dir) {
        Get-ChildItem -LiteralPath $dir -Filter '*.xml' | ForEach-Object {
            if ($_.LastWriteTime -lt $t0) { [void]$problemas.Add("resultado viejo, no se ejecutó en esta corrida: $($_.Name)"); return }
            $x = [xml](Get-Content -Raw -LiteralPath $_.FullName)
            $s = $x.testsuite
            $vistas[[string]$s.name] = @([int]$s.tests, [int]$s.failures, [int]$s.errors, [int]$s.skipped)
            if ([int]$s.failures + [int]$s.errors -gt 0) { [void]$problemas.Add("$($s.name): $($s.failures) fallos, $($s.errors) errores") }
            if ([int]$s.skipped -gt 0) { [void]$problemas.Add("$($s.name): $($s.skipped) omitidas") }
        }
    }
    $esperadas = [ordered]@{}
    foreach ($p in $Lock.pruebas_esperadas.base.PSObject.Properties) { $esperadas[$p.Name] = [int]$p.Value }
    if ($Robolectric) { foreach ($p in $Lock.pruebas_esperadas.robolectric.PSObject.Properties) { $esperadas[$p.Name] = [int]$p.Value } }
    foreach ($k in $esperadas.Keys) {
        if (-not $vistas.ContainsKey($k)) { [void]$problemas.Add("NO SE EJECUTÓ $k (se esperaban ≥ $($esperadas[$k]))") }
        elseif ($vistas[$k][0] -lt $esperadas[$k]) { [void]$problemas.Add("${k}: corrieron $($vistas[$k][0]) y se esperaban ≥ $($esperadas[$k])") }
    }
    $total = 0; foreach ($v in $vistas.Values) { $total += $v[0] }
    $Resumen.pasos.pruebas = [ordered]@{
        tarea = $tarea; codigo_gradle = $cod; total_ejecutadas = $total; clases = @($vistas.Keys | Sort-Object)
        esperadas = $esperadas; problemas = @($problemas); robolectric = [bool]$Robolectric
    }
    foreach ($k in ($vistas.Keys | Sort-Object)) { Info ("{0,-60} {1,3}" -f $k, $vistas[$k][0]) }
    if ($cod -ne 0 -or $problemas.Count -gt 0) {
        foreach ($p in $problemas) { Falta $p }
        Anotar "Pruebas JVM ($tarea)" 'fallo' (($problemas -join '; '))
        Detener 'Las pruebas fallaron o no se ejecutaron todas las previstas; no se continúa.'
    }
    Bien "Pruebas JVM: $total ejecutadas en $($vistas.Count) clases, todas las previstas, sin fallos ni omitidas"
    Anotar "Pruebas JVM ($tarea)" 'ejecutada' "$total pruebas en $($vistas.Count) clases, sin fallos"
    if (-not $Robolectric) { Anotar 'Pruebas Robolectric' 'pendiente' 'no se pidieron (-Robolectric); son opcionales' }
}

# ---------------------------------------------------------------- Lint con línea base HONESTA

# Líneas añadidas respecto al commit de referencia (compilación 54): archivo → lista de rangos, o 'TODO' si el archivo es nuevo.
function Lineas-Nuevas([string]$ref) {
    $mapa = @{}
    $r = Git-Seguro @('-C', $Raiz, 'diff', '-U0', '--no-color', '--no-ext-diff', $ref, '--')
    if ($r.Codigo -ne 0) { Detener "git diff contra $ref falló: $($r.Error)" }
    $archivo = $null; $esNuevo = $false
    foreach ($l in ($r.Salida -split "`n")) {
        $l = $l.TrimEnd("`r")
        if ($l -like '--- /dev/null') { $esNuevo = $true; continue }
        if ($l -like '--- *') { $esNuevo = $false; continue }
        if ($l -like '+++ /dev/null') { $archivo = $null; continue }
        if ($l -like '+++ b/*') {
            $archivo = $l.Substring(6)
            if ($esNuevo) { $mapa[$archivo] = 'TODO' } elseif (-not $mapa.ContainsKey($archivo)) { $mapa[$archivo] = New-Object System.Collections.ArrayList }
            continue
        }
        if ($archivo -and $l -match '^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@') {
            $ini = [int]$Matches[1]; $n = 1
            if ($Matches[2] -ne $null -and $Matches[2] -ne '') { $n = [int]$Matches[2] }
            if ($n -gt 0 -and $mapa[$archivo] -isnot [string]) { [void]$mapa[$archivo].Add(@($ini, ($ini + $n - 1))) }
        }
    }
    $u = Git-Seguro @('-C', $Raiz, 'ls-files', '--others', '--exclude-standard')
    foreach ($f in ($u.Salida -split "`n")) { $f = $f.Trim(); if ($f) { $mapa[$f] = 'TODO' } }
    return $mapa
}

# Devuelve la lista de problemas de la línea base que NO existían en la compilación 54 (o que no se pueden verificar).
function Validar-Baseline([string]$base) {
    $ref = [string]$Lock.referencia_compilacion_54.commit
    $ok = Git-Seguro @('-C', $Raiz, 'cat-file', '-e', "$ref^{commit}")
    if ($ok.Codigo -ne 0) { Detener "No tengo el commit de referencia $($ref.Substring(0,10)) en este clon. Ejecuta: git fetch origin  (o clona de nuevo el repositorio completo, sin --depth)." 2 }
    $nuevas = Lineas-Nuevas $ref
    $x = [xml](Get-Content -Raw -LiteralPath $base)
    $malos = New-Object System.Collections.ArrayList
    $total = 0
    foreach ($is in $x.SelectNodes('//issue')) {
        $total++
        foreach ($loc in $is.SelectNodes('location')) {
            # Las rutas de la línea base son relativas a app\ (p. ej. src\main\... o ..\local.properties): se resuelven
            # a una ruta completa y luego relativa a la raíz del repo, para compararlas con el diff.
            $f = [string]$loc.GetAttribute('file')
            $completa = $(if ([IO.Path]::IsPathRooted($f)) { $f } else { Join-Path (Join-Path $Raiz 'app') $f })
            $completa = [IO.Path]::GetFullPath($completa).Replace('\', '/')
            $rr = $Raiz.TrimEnd('\', '/').Replace('\', '/') + '/'
            if ($completa.StartsWith($rr, [StringComparison]::OrdinalIgnoreCase)) { $f = $completa.Substring($rr.Length) } else { $f = $completa }
            if (-not $nuevas.ContainsKey($f)) { continue }            # archivo sin cambios desde la compilación 54
            $rangos = $nuevas[$f]
            $id = [string]$is.GetAttribute('id')
            $linea = [string]$loc.GetAttribute('line')
            if ($rangos -is [string]) { [void]$malos.Add("$id en $f (archivo nuevo)"); continue }
            if ($linea -eq '') { [void]$malos.Add("$id en $f (sin número de línea: no se puede comprobar que ya existiera en la 54)"); continue }
            $n = [int]$linea
            foreach ($rg in $rangos) { if ($n -ge $rg[0] -and $n -le $rg[1]) { [void]$malos.Add("$id en ${f}:$n (línea añadida o cambiada después de la 54)"); break } }
        }
    }
    return [pscustomobject]@{ Malos = @($malos); Total = $total }
}

function Paso-Lint($ctx) {
    Titulo "Lint de la variante $Variante, con línea base"
    $tarea = "lint$Variante"
    $base = Join-Path $Raiz 'app\lint-baseline.xml'
    $meta = Join-Path $Raiz 'app\lint-baseline.meta.json'
    $creada = $false
    if (-not (Test-Path -LiteralPath $base) -or $ActualizarLineaBaseLint) {
        if (Test-Path -LiteralPath $base) { Remove-Item -Force -LiteralPath $base }
        if (Test-Path -LiteralPath $meta) { Remove-Item -Force -LiteralPath $meta }
        Info "Creando la línea base: debe contener SOLO lo que ya existía en la compilación 54 ($($Lock.referencia_compilacion_54.commit.Substring(0,10)))…"
        $null = Gradle $ctx @($tarea) -ToleraFallo   # la primera vez crea el archivo y termina "fallando"
        if (-not (Test-Path -LiteralPath $base)) {
            # Lint no encontró nada que registrar: no hay línea base que crear y el siguiente lint es el definitivo.
            Info 'Lint no registró problemas: no hace falta línea base.'
        } else {
            $v = Validar-Baseline $base
            if ($v.Malos.Count -gt 0) {
                Remove-Item -Force -LiteralPath $base
                foreach ($m in $v.Malos) { Falta "Lint: $m" }
                Anotar "Lint ($tarea)" 'fallo' "$($v.Malos.Count) problemas en código posterior a la compilación 54; la línea base NO se creó"
                Detener "Lint encontró $($v.Malos.Count) problema(s) en código añadido o cambiado después de la compilación 54. No se registran en la línea base (la ocultaría). Corrígelos o pásame la lista."
            }
            $h = (Get-FileHash -Algorithm SHA256 -LiteralPath $base).Hash.ToLower()
            $head = (Git-Seguro @('-C', $Raiz, 'rev-parse', 'HEAD')).Salida.Trim()
            $m = [ordered]@{ referencia = [string]$Lock.referencia_compilacion_54.commit; creada_sobre = $head; problemas_registrados = $v.Total; sha256 = $h; creada = (Get-Date).ToString('o') }
            [IO.File]::WriteAllText($meta, ($m | ConvertTo-Json), (New-Object System.Text.UTF8Encoding($false)))
            Anotar 'Línea base de lint' 'ejecutada' "$($v.Total) problemas registrados, todos anteriores a la compilación 54 según git diff"
            Aviso "Se crearon app\lint-baseline.xml y app\lint-baseline.meta.json ($($v.Total) problemas ya existentes en la 54, verificados contra el diff). Haz commit de AMBOS."
            $creada = $true
        }
    } else {
        if (-not (Test-Path -LiteralPath $meta)) { Detener 'Hay lint-baseline.xml pero falta lint-baseline.meta.json: la línea base no está verificada. Bórrala o usa -ActualizarLineaBaseLint.' }
        $m = Get-Content -Raw -LiteralPath $meta | ConvertFrom-Json
        $h = (Get-FileHash -Algorithm SHA256 -LiteralPath $base).Hash.ToLower()
        if ($m.sha256 -ne $h) { Detener 'lint-baseline.xml cambió desde que se verificó (la huella no coincide). Regenera con -ActualizarLineaBaseLint.' }
        if ($m.referencia -ne [string]$Lock.referencia_compilacion_54.commit) { Detener 'La línea base se verificó contra otra referencia. Regenera con -ActualizarLineaBaseLint.' }
        Bien "Línea base verificada (hecha sobre la compilación 54; $($m.problemas_registrados) problemas registrados)"
    }

    $cod = Gradle $ctx @($tarea) -ToleraFallo
    $rep = Join-Path $Raiz "app\build\reports\lint-results-$($Variante.ToLower()).xml"
    $cuenta = [ordered]@{}
    $nuevas = New-Object System.Collections.ArrayList
    if (Test-Path -LiteralPath $rep) {
        $x = [xml](Get-Content -Raw -LiteralPath $rep)
        foreach ($is in $x.SelectNodes('//issue')) {
            $sev = [string]$is.GetAttribute('severity')
            if (-not $cuenta.Contains($sev)) { $cuenta[$sev] = 0 }
            $cuenta[$sev] = $cuenta[$sev] + 1
            if ($sev -ne 'Error' -and $sev -ne 'Fatal') { [void]$nuevas.Add([string]$is.GetAttribute('id')) }
        }
    } else {
        Aviso "No encontré el informe de lint ($rep)."
    }
    $Resumen.pasos.lint = [ordered]@{ tarea = $tarea; codigo_gradle = $cod; linea_base_creada_ahora = $creada; no_registrados_por_severidad = $cuenta }
    if ($cod -ne 0) {
        Falta "Lint encontró problemas NUEVOS (ver app\build\reports\lint-results-$($Variante.ToLower()).html)"
        Anotar "Lint ($tarea)" 'fallo' 'problemas nuevos respecto a la línea base'
        Detener 'Lint falló.'
    }
    if ($nuevas.Count -gt 0) { Aviso "Lint: $($nuevas.Count) advertencia(s) nuevas que no detienen la compilación: $((@($nuevas | Select-Object -Unique | Select-Object -First 10)) -join ', ')" }
    Bien 'Lint: sin errores nuevos respecto a la línea base'
    Anotar "Lint ($tarea)" 'ejecutada' $(if ($nuevas.Count -gt 0) { "sin errores nuevos; $($nuevas.Count) advertencias nuevas" } else { 'sin problemas nuevos' })
}

# ---------------------------------------------------------------- Verificaciones del APK

function Ruta-Herramienta([string]$sdk, [string]$nombre) {
    $bt = Detectar-BuildTools $sdk
    if (-not $bt) { return $null }
    foreach ($ext in @('.bat', '.exe', '')) {
        $p = Join-Path $bt.FullName ($nombre + $ext)
        if (Test-Path -LiteralPath $p) { return $p }
    }
    return $null
}

# 16 KB: (1) cada .so del APK con segmentos LOAD de alineación >= 0x4000 (llvm-readelf);
# (2) el APK entero alineado a 16 KB (zipalign -c -P 16). Solo se declara "verificado" si TODO se pudo comprobar.
function Verificar-16KB($ctx, [string]$apk) {
    $res = [ordered]@{ readelf = 'pendiente'; zipalign = 'pendiente'; bibliotecas = [ordered]@{}; detalle = @() }
    $detalle = New-Object System.Collections.ArrayList

    $ndk = Join-Path $ctx.Sdk "ndk\$($Lock.herramientas.ndk)\toolchains\llvm\prebuilt"
    $rd = $null
    if (Test-Path -LiteralPath $ndk) { $rd = Get-ChildItem -LiteralPath $ndk -Recurse -Filter 'llvm-readelf*' -ErrorAction SilentlyContinue | Where-Object { $_.Extension -in @('', '.exe') } | Select-Object -First 1 }
    if (-not $rd) {
        Pendiente 'No encontré llvm-readelf en el NDK: NO se pudo verificar la alineación de las bibliotecas.'
        [void]$detalle.Add('falta llvm-readelf')
    } else {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $tmp = Join-Path $Cache 'apk-libs'
        if (Test-Path -LiteralPath $tmp) { Remove-Item -Recurse -Force -LiteralPath $tmp }
        New-Item -ItemType Directory -Force -Path $tmp | Out-Null
        $z = [IO.Compression.ZipFile]::OpenRead($apk)
        $mal = New-Object System.Collections.ArrayList
        try {
            foreach ($e in $z.Entries) {
                if ($e.FullName -notlike 'lib/*.so') { continue }
                $dst = Join-Path $tmp ($e.FullName.Replace('/', '_'))
                [IO.Compression.ZipFileExtensions]::ExtractToFile($e, $dst, $true)
                $o = (Invoke-Nativo -Exe $rd.FullName -Argumentos @('-lW', $dst)).Salida
                $vals = New-Object System.Collections.ArrayList
                foreach ($ln in ($o -split "`n")) {
                    if ($ln -match '^\s*LOAD\s') {
                        $tok = ($ln.Trim() -split '\s+')[-1]
                        if ($tok -match '^0x[0-9a-fA-F]+$') { [void]$vals.Add([Convert]::ToInt64($tok.Substring(2), 16)) }
                    }
                }
                if ($vals.Count -eq 0) { [void]$mal.Add("$($e.FullName): salida de readelf sin segmentos LOAD legibles (incompleto)"); $res.bibliotecas[$e.FullName] = 'sin datos'; continue }
                $min = [long]$vals[0]
                foreach ($vv in $vals) { if ([long]$vv -lt $min) { $min = [long]$vv } }
                $res.bibliotecas[$e.FullName] = ('0x{0:x}' -f $min)
                if ($min -lt 16384) { [void]$mal.Add("$($e.FullName): alineación 0x$('{0:x}' -f $min) < 0x4000") }
            }
        } finally { $z.Dispose() }
        $nombres = @($res.bibliotecas.Keys | ForEach-Object { Split-Path -Leaf $_ })
        foreach ($esp in $Lock.bibliotecas_nativas_esperadas) { if ($nombres -notcontains $esp) { [void]$mal.Add("falta la biblioteca esperada $esp en el APK") } }
        if ($res.bibliotecas.Count -eq 0) { [void]$mal.Add('el APK no trae ninguna biblioteca nativa (lib/*.so)') }
        foreach ($k in $res.bibliotecas.Keys) { Info "$k  alineación LOAD mínima: $($res.bibliotecas[$k])" }
        if ($mal.Count -gt 0) { $res.readelf = 'fallo'; foreach ($m in $mal) { Falta "16 KB: $m"; [void]$detalle.Add($m) } }
        else { $res.readelf = 'ok'; Bien "16 KB (ELF): $($res.bibliotecas.Count) bibliotecas, todas con alineación >= 0x4000" }
    }

    $za = Ruta-Herramienta $ctx.Sdk 'zipalign'
    if (-not $za) {
        Pendiente 'No encontré zipalign en build-tools: NO se pudo verificar la alineación del APK.'
        [void]$detalle.Add('falta zipalign')
    } else {
        $r = Invoke-Nativo -Exe $za -Argumentos @('-c', '-P', '16', '-v', '4', $apk)
        if ($r.Codigo -eq 0 -and $r.Todo -match 'Verification succesful|Verification successful') { $res.zipalign = 'ok'; Bien 'APK alineado a 16 KB (zipalign -c -P 16)' }
        elseif ($r.Todo -match '\(BAD|FAILED|Verification FAILED') { $res.zipalign = 'fallo'; Falta 'zipalign: el APK NO está alineado a 16 KB'; [void]$detalle.Add('zipalign reporta desalineación') }
        else { $res.zipalign = 'pendiente'; Pendiente "zipalign no dio un resultado concluyente (¿build-tools anterior a 35?): $($r.Todo.Trim().Split("`n")[0])"; [void]$detalle.Add('zipalign sin resultado concluyente') }
    }
    $res.detalle = @($detalle)
    return $res
}

# Firma: ¿verifica? ¿con qué certificado? La experimental y la prueba local llevan la de depuración; la de producción, otra.
function Verificar-Firma($ctx, [string]$apk) {
    $as = Ruta-Herramienta $ctx.Sdk 'apksigner'
    if (-not $as) { Pendiente 'No encontré apksigner: no se pudo verificar la firma.'; Anotar 'Firma del APK' 'pendiente' 'falta apksigner'; return $null }
    $env:JAVA_HOME = $ctx.Java.Home
    $r = Invoke-Nativo -Exe $as -Argumentos @('verify', '--print-certs', $apk)
    $dig = $null
    if ($r.Todo -match 'certificate SHA-256 digest:\s*([0-9a-fA-F]{64})') { $dig = $Matches[1].ToLower() }
    if ($r.Codigo -ne 0 -or -not $dig) { Falta 'apksigner no verificó la firma del APK.'; Anotar 'Firma del APK' 'fallo' 'apksigner no verificó'; return $null }
    $esDebug = ($dig -eq [string]$Lock.firma_depuracion_sha256)
    if ($script:FirmaProduccion -and $esDebug) { Falta 'El APK dice estar firmado con producción pero lleva la llave de DEPURACIÓN.'; Anotar 'Firma del APK' 'fallo' 'huella de depuración en un APK de producción'; Detener 'Firma incorrecta.' }
    if ($script:FirmaProduccion) { Bien "Firma de PRODUCCIÓN verificada. Huella SHA-256 del certificado: $dig  (anótala)"; Anotar 'Firma del APK' 'ejecutada' "producción, $dig" }
    else { Info "Firma: llave de depuración (pública), huella $dig"; Anotar 'Firma del APK' 'ejecutada' $(if ($esDebug) { 'depuración (pública), esperado para experimental o prueba local' } else { "huella inesperada $dig" }) }
    return $dig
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
    $tarea = "assemble$Variante"
    $null = Gradle $ctx @($tarea)
    $apk = Join-Path $Raiz "app\build\outputs\apk\$Sub\app-$Sub.apk"
    if (-not (Test-Path -LiteralPath $apk)) { Detener "No encontré el APK en $apk" }
    New-Item -ItemType Directory -Force -Path $Salidas | Out-Null
    $sufijo = $Sub
    if ($Variante -eq 'Release' -and -not $script:FirmaProduccion) { $sufijo = 'release-LLAVE-DEPURACION-NO-DISTRIBUIR' }
    $nombre = "Kosmofonic-local-$script:Numero-$sufijo.apk"
    $dest = Join-Path $Salidas $nombre
    Copy-Item -LiteralPath $apk -Destination $dest -Force
    $sha = (Get-FileHash -Algorithm SHA256 -LiteralPath $dest).Hash.ToLower()

    $al = Verificar-16KB $ctx $dest
    $est16 = 'ejecutada'
    if ($al.readelf -eq 'fallo' -or $al.zipalign -eq 'fallo') {
        Anotar 'Alineación de 16 KB' 'fallo' ($al.detalle -join '; ')
        Detener 'La verificación de 16 KB falló: el APK no cumple.'
    } elseif ($al.readelf -ne 'ok' -or $al.zipalign -ne 'ok') {
        $est16 = 'pendiente'
        Anotar 'Alineación de 16 KB' 'pendiente' ('verificación incompleta: ' + ($al.detalle -join '; '))
    } else {
        Anotar 'Alineación de 16 KB' 'ejecutada' "$($al.bibliotecas.Count) bibliotecas con LOAD >= 0x4000 y APK alineado (zipalign -P 16)"
    }
    $dig = Verificar-Firma $ctx $dest

    $tam = Medir-Apk $dest
    [IO.File]::WriteAllText((Join-Path $Salidas 'apk-tamano.json'), ($tam | ConvertTo-Json -Depth 6), (New-Object System.Text.UTF8Encoding($false)))
    foreach ($k in $tam.categorias.Keys) { Info ('{0,-28} {1,6} archivos {2,9:N2} MB' -f $k, $tam.categorias[$k].archivos, ($tam.categorias[$k].comprimido_bytes / 1MB)) }
    Bien ("APK: $dest  ({0:N1} MB)  SHA-256 $sha" -f ($tam.apk_bytes / 1MB))
    New-Item -ItemType Directory -Force -Path $Cache | Out-Null
    Set-Content -LiteralPath (Join-Path $Cache 'ultimo-numero.txt') -Value $script:Numero
    $Resumen.pasos.apk = [ordered]@{ archivo = $nombre; sha256 = $sha; bytes = $tam.apk_bytes; numero_compilacion = $script:Numero; alineacion_16kb = $al; huella_certificado = $dig; tamano = $tam }
    $script:ApkFinal = $dest
    if ($Variante -eq 'Release' -and $script:FirmaProduccion) { Aviso 'APK firmado con la llave de PRODUCCIÓN: no se instala sobre la app actual sin migrar (respaldo → desinstalar → instalar → restaurar).' }
    elseif ($Variante -eq 'Release') { Aviso 'APK Release con llave de depuración: SOLO prueba local. No lo compartas.' }
    else { Info 'La variante Experimental se instala AL LADO de tu Kosmofonic actual (id com.kosmofonic.app.exp). No toca tus datos.' }
}

function Paso-InstalarEnCelular($ctx) {
    Titulo 'Instalación en el celular (USB)'
    if ($Variante -ne 'Experimental') { Detener 'Por seguridad -InstalarEnCelular solo instala la variante Experimental (se instala al lado y no toca tus datos).' 2 }
    $adb = Join-Path $ctx.Sdk 'platform-tools\adb.exe'
    if (-not (Test-Path -LiteralPath $adb)) { $adb = Buscar-Comando 'adb' }
    if (-not $adb) { Pendiente 'No encontré adb (Android SDK Platform-Tools). Copia el APK al celular e instálalo a mano.'; Anotar 'Instalación en el celular' 'pendiente' 'sin adb'; return }
    $d = Invoke-Nativo -Exe $adb -Argumentos @('devices')
    $lineas = @($d.Salida -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '\sdevice$' })
    $fisicos = @($lineas | Where-Object { $_ -notmatch '^emulator-' })
    if ($fisicos.Count -ne 1) {
        Pendiente "Necesito exactamente UN celular físico conectado con depuración USB (encontré $($fisicos.Count)). Copia el APK a mano."
        Anotar 'Instalación en el celular' 'pendiente' "dispositivos físicos: $($fisicos.Count)"; return
    }
    $serie = ($fisicos[0] -split '\s+')[0]
    $r = Invoke-Nativo -Exe $adb -Argumentos @('-s', $serie, 'install', '-r', $script:ApkFinal)
    if ($r.Codigo -eq 0 -and $r.Todo -match 'Success') { Bien 'Instalada Kosmofonic EXP en tu celular (al lado de la app normal).'; Anotar 'Instalación en el celular' 'ejecutada' 'adb install -r: Success' }
    else { Falta "adb install falló: $($r.Todo.Trim())"; Anotar 'Instalación en el celular' 'fallo' $r.Todo.Trim() }
}

# ---------------------------------------------------------------- Principal

$script:CodigoSalida = 1
$script:ApkFinal = $null
$ctx = $null
try {
    Write-Host "Kosmofonic · compilación local · acción: $Accion · variante: $Variante" -ForegroundColor White
    $ctx = Paso-Verificar

    if ($Accion -eq 'Verificar') {
        if ($InstalarFaltantes -and $ctx.Faltan.Count -gt 0) {
            if ($ctx.Criticos -contains 'jdk' -or $ctx.Criticos -contains 'sdk') { Detener 'Antes de instalar componentes hace falta un JDK y un Android SDK.' 2 }
            Paso-InstalarFaltantes $ctx
            $ctx.Criticos = @($ctx.Criticos | Where-Object { $_ -ne 'componentes_sdk' })
        }
        Write-Host ''
        if ($ctx.Criticos.Count -eq 0) {
            Write-Host '  LISTO PARA COMPILAR. Siguiente comando:  tools\compilar.cmd' -ForegroundColor Green
            $script:CodigoSalida = 0
        } else {
            Write-Host "  NO está listo: faltan $($ctx.Criticos -join ', ')." -ForegroundColor Red
            if ($ctx.Criticos -contains 'componentes_sdk') { Write-Host '  Para instalar los componentes del SDK que faltan:  tools\comprobar.cmd -InstalarFaltantes' -ForegroundColor Yellow }
            $script:CodigoSalida = 2
        }
        Write-Host '  (Solo verificación: no se cambió nada salvo lo que autorizaste.)'
        exit $script:CodigoSalida
    }

    if (-not $ctx.Git) { Detener 'Falta git.' 2 }
    if (-not $ctx.Java) { Detener "Falta un JDK $($Lock.herramientas.jdk_minimo)+ (con javac)." 2 }
    if (-not $ctx.Sdk) { Detener 'Falta el Android SDK.' 2 }
    if (-not $ctx.Rutas.Habilitado -and -not $IgnorarRutasLargas) { Detener 'Activa las rutas largas de Windows (ver arriba) y reinicia; si no, la compilación fallará de forma confusa.' 2 }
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
    if (-not $gr) { Detener 'No pude obtener Gradle.' }
    $ctx.GradleExe = $gr.Exe

    # Release: se valida la firma ANTES de bajar y copiar recursos
    if ($Accion -in @('Pruebas', 'Lint', 'Apk', 'Todo')) { Preparar-Entorno $ctx }
    if ($Accion -in @('Recursos', 'Pruebas', 'Lint', 'Apk', 'Todo')) { Paso-Recursos }
    if ($Accion -in @('Pruebas', 'Todo')) { Paso-Pruebas $ctx }
    if ($Accion -in @('Lint', 'Todo')) { Paso-Lint $ctx }
    if ($Accion -in @('Apk', 'Todo')) { Paso-Apk $ctx }
    if ($InstalarEnCelular -and $script:ApkFinal) { Paso-InstalarEnCelular $ctx }
    if ($InstalarEnCelular -and -not $script:ApkFinal) { Anotar 'Instalación en el celular' 'pendiente' 'no se generó APK en esta corrida' }
    $script:CodigoSalida = 0
} catch {
    if ($script:CodigoSalida -eq 0) { $script:CodigoSalida = 1 }
    Write-Host "  (detalle: $($_.Exception.Message))" -ForegroundColor DarkGray
    if ($_.ScriptStackTrace) { Write-Host $_.ScriptStackTrace -ForegroundColor DarkGray }
} finally {
    Remove-Item Env:KOSMOFONIC_KS_PASS, Env:KOSMOFONIC_KEY_PASS, Env:KOSMOFONIC_KEYSTORE, Env:KOSMOFONIC_KEY_ALIAS -ErrorAction SilentlyContinue
}

# ---------------------------------------------------------------- Resumen honesto
$fallos = @($Verificaciones | Where-Object { $_.estado -eq 'fallo' })
$pend = @($Verificaciones | Where-Object { $_.estado -eq 'pendiente' })
$estado = 'fallo'
if ($script:CodigoSalida -eq 0) { $estado = $(if ($fallos.Count -gt 0) { 'fallo' } elseif ($pend.Count -gt 0) { 'compilado_con_verificaciones_pendientes' } else { 'verificado' }) }
$Resumen.fin = (Get-Date).ToString('o')
# Qué código se compiló: sin esto no se sabe a qué commit corresponde el APK.
try {
    $c = Git-Seguro @('rev-parse', 'HEAD')
    if ($c.Codigo -eq 0) { $Resumen.commit = "$($c.Salida)".Trim() }
    $s = Git-Seguro @('status', '--porcelain', '--untracked-files=no')
    if ($s.Codigo -eq 0) { $Resumen.cambios_sin_confirmar = [bool]"$($s.Salida)".Trim() }
} catch { }
$Resumen.estado_general = $estado
$Resumen.verificaciones = @($Verificaciones)
try {
    New-Item -ItemType Directory -Force -Path $Salidas | Out-Null
    [IO.File]::WriteAllText((Join-Path $Salidas 'resumen-compilacion.json'), ($Resumen | ConvertTo-Json -Depth 8), (New-Object System.Text.UTF8Encoding($false)))
} catch { }

Write-Host ''
Write-Host '== Resumen' -ForegroundColor Cyan
foreach ($v in $Verificaciones) {
    $color = $(if ($v.estado -eq 'ejecutada') { 'Green' } elseif ($v.estado -eq 'pendiente') { 'Yellow' } else { 'Red' })
    Write-Host ("  {0,-11} {1}: {2}" -f $v.estado.ToUpper(), $v.nombre, $v.detalle) -ForegroundColor $color
}
if ($estado -eq 'verificado') { Write-Host '  TODO EJECUTADO Y VERIFICADO. Resumen en salidas\resumen-compilacion.json' -ForegroundColor Green; exit 0 }
if ($estado -eq 'compilado_con_verificaciones_pendientes') { Write-Host '  COMPILÓ, pero hay verificaciones PENDIENTES (arriba). No lo des por verificado.' -ForegroundColor Yellow; exit 3 }
exit $(if ($script:CodigoSalida -ne 0) { $script:CodigoSalida } else { 1 })

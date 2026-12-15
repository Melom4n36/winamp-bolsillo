<#
.SYNOPSIS
  Crea TU llave de firma de producción de Kosmofonic, FUERA del repositorio.

.DESCRIPTION
  - Usa el keytool del JDK. La llave se guarda en la carpeta que indiques (por omisión
    %USERPROFILE%\kosmofonic-firma), NUNCA dentro del repositorio.
  - Las contraseñas se piden aquí y no se muestran ni se guardan en ningún archivo.
  - Al final muestra la HUELLA SHA-256 del certificado: anótala; sirve para comprobar que un APK
    está firmado por ti (apksigner verify --print-certs).
  - NO migra nada ni toca tu app instalada. Úsalo solo cuando hayas autorizado la migración
    (docs/migracion-firma-y-datos.md, compuerta C).
  Si pierdes esta llave o su contraseña NO podrás actualizar la app firmada con ella. Haz DOS copias
  en medios distintos (p. ej. un USB cifrado con BitLocker y tu gestor de contraseñas).
#>
[CmdletBinding()]
param([string]$Carpeta = (Join-Path $env:USERPROFILE 'kosmofonic-firma'), [string]$Alias = 'kosmofonic-produccion')
Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$Raiz = Split-Path -Parent $PSScriptRoot
if ((Resolve-Path -LiteralPath (New-Item -ItemType Directory -Force -Path $Carpeta)).Path.StartsWith($Raiz, [StringComparison]::OrdinalIgnoreCase)) { throw 'La carpeta de la llave no puede estar dentro del repositorio.' }
$kt = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\keytool.exe'))) { $kt = Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
if (-not $kt) { $c = Get-Command keytool -ErrorAction SilentlyContinue; if ($c) { $kt = $c.Source } }
if (-not $kt) { $as = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\keytool.exe'; if (Test-Path $as) { $kt = $as } }
if (-not $kt) { throw 'No encontré keytool (viene con el JDK / Android Studio).' }
$ks = Join-Path $Carpeta 'kosmofonic-produccion.p12'
if (Test-Path -LiteralPath $ks) { throw "Ya existe $ks. No la sobrescribo." }
function Plano($ss) { $b = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($ss); try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($b) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) } }
$p1 = Plano (Read-Host 'Contraseña nueva para la llave (mínimo 12 caracteres)' -AsSecureString)
$p2 = Plano (Read-Host 'Repítela' -AsSecureString)
if ($p1 -ne $p2 -or $p1.Length -lt 12) { throw 'Las contraseñas no coinciden o son demasiado cortas.' }
$dn = Read-Host 'Tu nombre para el certificado (CN)'
$env:KOSMOFONIC_TMP_PASS = $p1   # keytool la lee del entorno: no queda en la línea de comandos
& $kt -genkeypair -v -storetype PKCS12 -keystore $ks -alias $Alias -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=$dn, O=Kosmofonic" -storepass:env KOSMOFONIC_TMP_PASS -keypass:env KOSMOFONIC_TMP_PASS
if ($LASTEXITCODE -ne 0) { throw 'keytool falló.' }
Write-Host ''
Write-Host "Llave creada: $ks" -ForegroundColor Green
Write-Host 'Huella SHA-256 del certificado (anótala en tu gestor de contraseñas):'
& $kt -list -v -keystore $ks -alias $Alias -storepass:env KOSMOFONIC_TMP_PASS | Select-String 'SHA256'
Remove-Item Env:KOSMOFONIC_TMP_PASS -ErrorAction SilentlyContinue
$p1 = $null; $p2 = $null
Write-Host ''
Write-Host 'AHORA: copia el archivo .p12 a un segundo medio. Sin la llave y su contraseña no se puede actualizar la app.' -ForegroundColor Yellow

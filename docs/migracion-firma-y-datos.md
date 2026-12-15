# Diseño de la migración de firma y datos

**Estado:** DISEÑO. No se ejecutó nada irreversible. Cada compuerta marcada 🔒 necesita tu autorización expresa.
**Base:** compilación 54 (`aa8e12b`) · rama `linea-base-1.0` · 15 dic 2026

## 0. Lo que cambia con tu contexto

Hay **una sola instalación** (la tuya) y nadie más tiene el APK. Eso simplifica casi todo: no hace falta versión puente, no hay usuarios que migrar a la vez y los identificadores de MediaStore de tu celular seguirán siendo válidos después de reinstalar (MediaStore es del sistema, no de la app). Lo que sigue importando: la llave de depuración es pública, así que **antes de dar el APK a cualquier otra persona** la app debe estar firmada con una llave que solo tú tengas.

## 1. Principios

1. Primero se prueba en paralelo, sin tocar lo instalado (variante `.exp`); después se decide.
2. La llave de producción se crea en tu equipo, fuera del repositorio, y nunca viaja a GitHub.
3. Nada se desinstala hasta que un respaldo se haya restaurado con éxito en otra instalación y comparado.
4. La llave antigua **no** es un mecanismo de reversión seguro (está pública); la reversión es el respaldo.
5. Una identidad de canción desde el principio, para no migrar dos veces (§3).

## 2. Firma de producción

| Tema | Decisión |
|---|---|
| Quién la genera | Tú, con `tools/crear-llave.ps1` (pide la contraseña en pantalla; usa `keytool` del JDK). Yo no genero ni veo la llave. |
| Formato | PKCS12 (`.p12`), RSA 4096, validez ~30 años, alias `kosmofonic-produccion`. |
| Dónde vive | `%USERPROFILE%\kosmofonic-firma\` (el script rechaza una carpeta dentro del repo). `.gitignore` bloquea `*.p12`, `*.jks`, `*.pfx`, `keystore.properties`, `firma-produccion/`; la verificación ligera de CI falla si se versiona una llave nueva. |
| Copias | Dos, en medios distintos (USB con BitLocker + gestor de contraseñas para la contraseña y la huella SHA-256). Perderla = no poder actualizar la app nunca más. |
| Uso | `tools\compilar.ps1 -Variante Release -LlaveProduccion <ruta>`: pide alias y contraseñas, las pasa a Gradle solo como variables de entorno de ese proceso y las borra al terminar. Si no pasas `-LlaveProduccion`, todo sigue firmándose como hoy. |
| CI | No se guarda la llave en GitHub. Los APK firmados con ella se compilan **solo en tu laptop**; CI solo compila experimentales. (Si algún día quisieras firmar en CI, sería un secreto de Actions: decisión aparte y explícita.) |
| Play | No es prioridad. Si algún día se publica, se usará otra llave de subida (Play App Signing); no se reutiliza esta para eso sin decidirlo. |

## 3. Identidad musical independiente de MediaStore

**Problema (ADD-01):** hoy una canción es `content://media/external/audio/media/<id>`; el id es local y cambia si MediaStore reindexa o se restaura en otro celular, y Android deja abrir un id que ahora apunta a **otra** canción.

**Modelo propuesto** (una sola vez, usado por colas, listas, favoritos, historial, respaldos, M3U y caché de portadas):

| Campo | Qué es | Estabilidad |
|---|---|---|
| `tid` | UUID propio de Kosmofonic, asignado la primera vez que se ve la pista | Estable para siempre; es lo que guardan listas y respaldos |
| `uri` | Localizador actual (MediaStore o SAF) | Volátil; se actualiza |
| `relPath` + `nombre` | Carpeta relativa y nombre de archivo | Estable mientras no muevas el archivo |
| `bytes`, `duracionMs` | Tamaño y duración | Estables |
| `huellaRapida` | SHA-1 de los primeros y últimos 64 KB + tamaño, calculada en segundo plano | Sobrevive a mover/renombrar; no cambia si no cambia el audio |
| `titulo`, `artista`, `album`, `pista` (normalizados) | Etiquetas | Estables salvo que las edites |

**Regla de validación (lo que pediste):** una URI **no** se acepta porque Android la abra. Se acepta solo si lo que hay detrás coincide con la pista esperada:

1. Se lee lo que hay en esa URI (duración, tamaño, etiquetas y, si hace falta, `huellaRapida`).
2. Puntaje: `huellaRapida` igual = **exacta**. Sin huella: duración (±1.5 s) + título + artista (normalizados) iguales = **probable**; solo uno de los dos grupos = **dudosa**; ninguno = **otra canción** (se rechaza).
3. Si la URI no valida: se busca por `relPath+nombre`, luego por `huellaRapida` en la biblioteca, luego por (título+artista+duración).
4. Un único candidato exacto/probable → se reconecta y se actualiza `uri`. Varios candidatos o solo dudosos → **ambigua**: no se reproduce sola; queda marcada para que elijas. Ninguno → **perdida** (se conserva la entrada con sus etiquetas para poder reconectarla después).

Esto reemplaza el comportamiento actual de `Backup.reconnect` (primer archivo con el mismo nombre gana) y de `canRead` (basta que se abra).

## 4. Repositorio unificado y persistencia

- Un `TrackRepository` único (SQLite del framework, sin dependencias nuevas) con `pistas`, `listas` y `lista_items(lista, posicion, tid)`. Los demás módulos dejan de abrir `MediaMetadataRetriever`/`DocumentFile` por su cuenta.
- Escrituras siempre atómicas (transacción SQLite o archivo temporal + renombrar). Nombre de lista ≠ nombre de archivo (id interno), con lo que desaparecen las colisiones y las listas ocultas por empezar con `_` (AUD-02).
- **Migración de listas existentes** (se hace una vez, la primera vez que arranca la versión nueva):
  1. Leer `playlists/*.json` actuales (formato v1: solo URIs).
  2. Para cada URI, resolver etiquetas/duración/tamaño; crear `tid`; ver §3 para las que no se puedan leer (quedan *perdidas*, no se borran).
  3. Escribir la base nueva; conservar los JSON viejos como `playlists.v1.bak/` hasta que confirmes que todo está bien.
  4. Si algo falla, se sigue usando el formato v1 (la app no pierde listas).

## 5. Respaldo versionado y restauración transaccional

**Qué guarda hoy el respaldo v1** (leído de `Backup.kt`): todos los ajustes (`ajustes.json`, incluye favoritos, ecualizador, skin, calidad), `playlists/` (listas y la cola en curso con su posición), `skins/` (incluye las copias de los 69 incluidos), `miwinamp/` y `textures/`. No guarda `errores/`. El campo `version` se escribe pero nunca se lee.

**Formato v2** (`.kosmo.zip`):

```
manifest.json      { formato:"kosmofonic-respaldo", version:2, creado, app:{version,codigo}, dispositivo,
                     conteos, archivos:[{ruta, bytes, sha256}] , sha256_manifiesto }
ajustes.json       claves permitidas con tipo (lista blanca; lo demás se ignora)
biblioteca.json    pistas (tid + etiquetas + relPath + bytes + duración + huellaRapida)
listas/*.json      v2: [{tid}] + posición; la cola en curso aparte
skins/ miwinamp/ textures/   igual que v1
```
v2 sabe **leer** v1 (se convierte con la migración de §4). Límites: máx. 5,000 entradas, 512 MB descomprimido, razón de compresión máx. 100:1, nombres sin `..` ni `/` anidados.

**Restauración transaccional:**

1. **Validar sin escribir nada:** abrir el zip, comprobar manifiesto, versión, límites, sumas SHA-256 y esquema de ajustes/listas. Si algo falla → se cancela y no se cambió nada.
2. **Extraer a `restore-staging/<id>/`** (carpeta nueva, no toca los datos vivos).
3. **Instantánea de reversión:** exportar el estado actual a `rollback/<id>.kosmo.zip` (con el mismo exportador).
4. **Aplicar:** renombrar carpetas con intercambio atómico (`playlists`→`playlists.old`, `staging/playlists`→`playlists`, etc.) y aplicar los ajustes en un único `commit()` ya validados.
5. **Diario:** un archivo `restore.journal` marca «iniciado/terminado». Si la app muere a la mitad, al arrancar se detecta un diario incompleto y se **revierte** desde la instantánea.
6. Tras éxito se conserva `rollback/` 7 días y se avisa cuántas pistas quedaron *exactas / probables / ambiguas / perdidas*.

Todo esto se escribe como lógica pura (sin `Context`) para probarla en JVM con carpetas temporales, incluidas pruebas de zip truncado, zip bomba, ajustes con tipos incorrectos y caída a mitad.

## 6. Reconexión segura de archivos ambiguos

Se usa §3. Dos `01 Intro.mp3` de álbumes distintos dejan de confundirse porque la duración, la huella y las etiquetas los distinguen; si siguen empatados, la entrada queda **ambigua** y la UI (en una fase posterior) pide elegir. Mientras no haya UI, el comportamiento seguro es no reproducirla.

## 7. Plan de ejecución para tu única instalación

| # | Compuerta | Qué ocurre | Reversible | ¿Autorización? |
|---|---|---|---|---|
| A | **Probar el respaldo sin riesgo** | Compilar `Experimental` (`.exp`, se instala **al lado**). En tu Kosmofonic actual: *Respaldar*. En la `.exp` (vacía): *Restaurar* ese respaldo. Comparar listas, favoritos, EQ, skin, cola. | Sí: se desinstala la `.exp` | No (es una app aparte) |
| B | Si A falla | Se corrige el respaldo en la `.exp` y se repite A. **No se hace versión puente** salvo que A demuestre que hay datos que el respaldo v1 no guarda. | Sí | No |
| C | **Crear tu llave** | `tools\crear-llave.ps1` en tu equipo; dos copias; anotar la huella. | Sí (se puede borrar si no se usó) | 🔒 Tú la ejecutas |
| D | **Compilar con la llave nueva** | `compilar.ps1 -Variante Release -LlaveProduccion …`. Verificar huella con `apksigner verify --print-certs`. No se instala todavía. | Sí | 🔒 |
| E | **El cambio** | Respaldar (el más nuevo) → copiar el `.zip` a tu PC y comparar el hash → desinstalar la app vieja → instalar la firmada con la llave nueva → restaurar → checklist. | **No** (se borran los datos internos de la app vieja) | 🔒 expresa |
| F | Contingencia | Si el checklist falla: reinstalar el APK 54 que guardaste (con su SHA-256) y restaurar el mismo respaldo. Es una **salida de emergencia temporal**, no un mecanismo de seguridad: ese APK usa la llave pública. Se destruye cuando E quede validada. | Parcial | 🔒 |

El ciclo A–B puede hacerse hoy mismo con la compilación de diagnóstico. C–F esperan tu autorización.

## 8. Transición a repositorio privado sin gastar Actions

Antes (mientras es público, sin costo): fusionar la rama a `main` **solo con tu orden**; con `build.yml` ya manual, `verificar.yml` solo en *pull requests* y `skins.yml` solo ante cambios a `pedido.txt`, ningún `push` normal lanza trabajos.

Después de pasar a privado (🔒 tu orden): GitHub Free da una cuota mensual de cómputo para repos privados (la documentación vigente la describe como **$12 USD de uso incluido al mes**; antes eran 2,000 minutos; confírmalo en *Settings → Billing*). Una compilación completa en la nube cuesta del orden de 6–10 minutos (estimación, no medida: no pude leer los registros de Actions) y el flujo ya no se dispara solo, así que el consumo sería el de los hitos que tú lances. Los artefactos duran 14 días para no acumular almacenamiento.

**Historial de Git (ADD-23):** aunque el repo pase a privado, el historial conserva la llave de depuración y los recursos de terceros, y cualquier copia o *fork* tomado mientras fue público sigue existiendo. Opciones, de menor a mayor impacto: (1) dejarlo así — la llave de depuración deja de importar en cuanto firmes con la nueva; (2) reescribir el historial con `git filter-repo` para quitar skins/llave (irreversible, cambia todos los commits, hay que volver a clonar); (3) crear un repositorio privado nuevo con historia limpia. No se hace nada sin tu decisión. Antes, revisa *Insights → Forks* para saber si hubo copias.

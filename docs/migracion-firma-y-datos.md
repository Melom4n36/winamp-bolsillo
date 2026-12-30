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
| `huellaRapida` | SHA-256 de los primeros 64 KB + los últimos 64 KB + el tamaño en bytes, calculada en segundo plano | Sobrevive a mover/renombrar. **Es una pista fuerte, no una prueba** (ver §3.1) |
| `titulo`, `artista`, `album`, `pista` (normalizados) | Etiquetas | Estables salvo que las edites |

**Regla de validación (lo que pediste):** una URI **no** se acepta porque Android la abra. Se acepta solo si lo que hay detrás coincide con la pista esperada:

1. Se lee lo que hay en esa URI (duración, tamaño, etiquetas y, si hace falta, `huellaRapida`).
2. Puntaje: `huellaRapida` igual = **exacta**. Sin huella: duración (±1.5 s) + título + artista (normalizados) iguales = **probable**; solo uno de los dos grupos = **dudosa**; ninguno = **otra canción** (se rechaza).
3. Si la URI no valida: se busca por `relPath+nombre`, luego por `huellaRapida` en la biblioteca, luego por (título+artista+duración).
4. Un único candidato exacto/probable → se **propone** y `uri` se actualiza solo cuando lo confirmas. Varios candidatos o solo dudosos → **ambigua**: no se reproduce sola; queda marcada para que elijas. Ninguno → **perdida** (se conserva la entrada con sus etiquetas para poder reconectarla después).

Esto reemplaza el comportamiento actual de `Backup.reconnect` (primer archivo con el mismo nombre gana) y de `canRead` (basta que se abra).

### 3.1 Límites de la huella parcial (lo que NO garantiza)

La huella solo lee los extremos del archivo, así que tiene límites que el diseño debe asumir, no esconder:

| Situación | Qué pasa con la huella | Consecuencia en el diseño |
|---|---|---|
| Dos archivos distintos que comparten extremos y tamaño (caso raro: mismo audio con un tramo central editado, o silencios idénticos al inicio y fin) | **Falsa coincidencia**: la huella es igual y el contenido no | La huella sola **nunca** alcanza para «exacta» si la duración difiere más de 50 ms o las etiquetas contradicen: se baja a *probable* |
| El archivo se modificó solo en el centro (recorte, edición) con el mismo tamaño | La huella no lo detecta | Aceptado: es una pista de identidad, no un control de integridad. Si hace falta certeza, se calcula la huella completa **bajo demanda** (solo para desempatar, no en el escaneo) |
| El mismo tema en dos codificaciones (MP3 y FLAC, o 128 y 320 kbps) | Huellas distintas, mismo tema | Se tratan como pistas **distintas** con candidata «mismo tema»; nunca se fusionan solas |
| Se reetiquetó el archivo (cambian los bytes del encabezado ID3 al inicio) | **La huella cambia** aunque el audio sea igual | Ver §3.2: la huella inicial deja de coincidir pero tamaño+duración+ruta siguen sirviendo |
| Archivos muy cortos (< 128 KB) | Los extremos se solapan: equivale a la huella completa | Sin problema |
| Archivo en la nube / aún copiándose / sin permiso de lectura | No se puede calcular | La huella queda **pendiente**, no inventada; la pista conserva su `tid` |

Por eso la validación es por **puntaje con varias señales** (§3) y no por un único dato.

### 3.2 Cambios de metadatos que no alteran el audio

Editar etiquetas (título, artista, carátula) con otra app modifica los bytes del archivo y puede cambiar su tamaño y su huella, pero no el audio. Para no perder la pista:

1. Se guardan **dos** huellas: la del archivo y, cuando se pueda, una de «solo audio» (se salta el encabezado ID3/Vorbis/MP4 al calcularla). La de solo audio es la que sobrevive a un reetiquetado.
2. Si cambió la huella del archivo pero coinciden `relPath+nombre` **y** duración (±1.5 s): es la misma pista con metadatos nuevos → se acepta como *probable*, se actualizan etiquetas y huella **solo tras confirmar** (§3.3) cuando la huella de solo audio tampoco coincide.
3. Las etiquetas guardadas en listas y respaldos son una **copia de referencia**, no la verdad: si el archivo trae otras, se muestran las del archivo y se anota que cambiaron.

### 3.3 Confirmación antes de sustituir

> **Vigente desde EXP74 (30 dic 2026):** ninguna coincidencia, tampoco la «exacta», sustituye sola. Toda sustitución la confirma la persona, canción por canción. `tid`, el repositorio de pistas y la huella de solo audio siguen **diseñados, no implementados**.

Reglas, sin excepción, para reconectar o sustituir una pista:

- **Exacta** (huella igual **y** duración compatible **y** nada contradictorio): se propone como la evidencia más alta, pero **también espera tu confirmación**.
- **Probable** (varias señales coinciden, la huella no): **no** sustituye sola. Se queda en una lista «por confirmar» con ambas versiones lado a lado (ruta, duración, etiquetas, tamaño) y tú aceptas o rechazas.
- **Dudosa o ambigua** (varias candidatas): no se reproduce ni se sustituye; tú eliges.
- **Perdida**: se conserva la entrada con sus etiquetas.
- Ninguna acción automática **borra** ni **sustituye** una entrada ni una pista del respaldo. Lo que no confirmes se queda **sin reconectar**; es el comportamiento seguro por omisión.

## 4. Repositorio unificado y persistencia

- Un `TrackRepository` único (SQLite del framework, sin dependencias nuevas) con `pistas`, `listas` y `lista_items(lista, posicion, tid)`. Los demás módulos dejan de abrir `MediaMetadataRetriever`/`DocumentFile` por su cuenta.
- Escrituras siempre atómicas (transacción SQLite o archivo temporal + renombrar). Nombre de lista ≠ nombre de archivo (id interno), con lo que desaparecen las colisiones y las listas ocultas por empezar con `_` (AUD-02).
- **Migración de listas existentes** (se hace una vez, la primera vez que arranca la versión nueva):
  1. Leer `playlists/*.json` actuales (formato v1: solo URIs).
  2. Para cada URI, resolver etiquetas/duración/tamaño; crear `tid`; ver §3 para las que no se puedan leer (quedan *perdidas*, no se borran).
  3. Escribir la base nueva; conservar los JSON viejos como `playlists.v1.bak/` hasta que confirmes que todo está bien.
  4. Si algo falla, se sigue usando el formato v1 (la app no pierde listas).

## 5. Respaldo versionado y restauración transaccional

> **Estado tras el Encargo 03 (dic-2026):** la restauración transaccional con diario, la validación completa del zip, el manifiesto con SHA-256 y la reconexión que no sustituye en silencio están **implementados** en una variante más sencilla que este diseño (ver `informe-encargo-03-respaldos.md`): sin `rollback.kosmo.zip` completo (la reversión usa `restauracion/previo/<id>` con las carpetas y la foto de ajustes), sin `biblioteca.json` ni `tid` (siguen **solo diseñados**). El formato real es v1 + `manifest.json` + `pistas` dentro de cada lista.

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

### 5.1 Restauración interrumpida, recuperación e integridad

| Momento en que se interrumpe (batería, cierre forzado, falta de espacio) | Estado en disco | Qué hace la app al volver a abrir |
|---|---|---|
| Durante la validación (paso 1) | Nada escrito | Nada que recuperar |
| Durante la extracción (paso 2) | Solo `restore-staging/<id>/` incompleta | Se borra la carpeta *staging* (no hay datos vivos tocados); aviso «restauración cancelada, tus datos siguen igual» |
| Después de la instantánea y antes de aplicar (paso 3→4) | Datos vivos intactos + `rollback/<id>.kosmo.zip` | Igual que arriba; se conserva la instantánea |
| A mitad de los intercambios de carpetas (paso 4) | Mezcla de carpetas nuevas y `.old`; diario «iniciado» | **Revertir**: se restauran las carpetas `.old` y se aplican los ajustes de la instantánea; se verifica con el manifiesto antes de dar por buena la reversión |
| Después de aplicar y antes de cerrar el diario | Datos nuevos completos; diario «iniciado» | Se **verifica** contra `manifest.json` (SHA-256 de cada archivo): si todo coincide se cierra el diario como terminado; si no, se revierte |
| Falla la propia reversión | Instantánea intacta | Se detiene, no toca nada más, **conserva** `rollback/`, `.old` y *staging*, y muestra la ruta para recuperarlo a mano |

Integridad:

- Cada archivo del respaldo lleva su SHA-256 en el manifiesto; el manifiesto lleva el suyo. Si no coincide, **no se restaura** (se rechaza en el paso 1).
- Se comprueba el espacio libre (≥ 2× el tamaño descomprimido) **antes** de empezar.
- Los pasos de reemplazo son renombrados dentro del mismo volumen (atómicos); los ajustes se aplican con un único `commit()`.
- El diario se escribe con `fsync` antes de cada fase; un diario ilegible se trata como «incompleto» (se revierte, nunca se avanza).
- La restauración **no borra** `.old` ni `rollback/` por sí sola: caducan a los 7 días **y** solo después de un arranque exitoso posterior.

### 5.2 Conservación de los datos de la instalación original

Principio rector de toda la migración: **la instalación original nunca se modifica ni se borra mientras no se haya validado la nueva.**

1. Las compuertas A–B usan la variante `.exp`, que es **otra app** con otro almacenamiento: no lee ni escribe los datos de la instalación estable. El respaldo se crea desde la original (solo lectura) y se restaura en la `.exp`.
2. El respaldo nunca reemplaza al original: se escribe en un archivo nuevo con nombre con fecha; no se sobrescribe ninguno anterior.
3. La migración de listas (§4) deja `playlists.v1.bak/` intacta y vuelve al formato v1 si algo falla.
4. Los archivos de música **no se tocan** en ningún paso (la app solo los lee).
5. Antes de la compuerta E (la única irreversible) deben existir **dos copias** del último respaldo fuera del celular, con su SHA-256 anotado, y haberse comprobado que la `.exp` lo restaura entero. Sin esas tres cosas, E no se ejecuta.
6. No se migra ni se crea la llave de producción en esta fase.

Todo esto se escribe como lógica pura (sin `Context`) para probarla en JVM con carpetas temporales, incluidas pruebas de zip truncado, zip bomba, ajustes con tipos incorrectos y caída a mitad.

## 6. Reconexión segura de archivos ambiguos

Se usa §3. Dos `01 Intro.mp3` de álbumes distintos dejan de confundirse porque la duración, la huella y las etiquetas los distinguen; si siguen empatados, la entrada queda **ambigua** y la revisión de pendientes pide elegir. Hoy la app solo usa nombre, tamaño, duración (cuando la conoce) y huella parcial; no sustituye nada sin confirmación (§3.3).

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

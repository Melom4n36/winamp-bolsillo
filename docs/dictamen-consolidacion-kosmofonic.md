# Dictamen de consolidación de Kosmofonic

**Fecha:** 1 ene 2027 · **Estado:** candidata de código. **No está compilada como APK ni probada en Android.**

## 1. Objetivo y alcance completado

Encargo: consolidar Kosmofonic como reproductor de uso diario. Se cerraron los seis límites de recuperación, se añadieron favoritas de canciones y skins, mapa de radio y regiones por tandas, se corrigió la guía y el resumen de compilación. Partes B, C y E: solo lo que figura aquí; el resto no se volvió a auditar de extremo a extremo en este encargo.

## 2. Rama y SHA

- Rama: `experimental/barras-exp63`
- Base: `7f0321e3e99a6b05611d13b4ae6dc55d8a993a12`
- Último commit de código: `8f7ad7a36b83ee62567df6dbeafafc5ae0b53236` (los posteriores son documentación)
- `main`: `aa8e12be9a2d1b866b369a2a93d3dded097cc38f`, sin cambios

## 3. Commits por bloque

| Commit | Bloque |
|---|---|
| `29add47` | A1: recuperación de datos y pedidos pendientes |
| `0ad1eaf` | F: «Cerrar» desde Ayuda; commit en el resumen de compilación |
| `846dcc6` | C: favoritas de canciones y skins |
| `a863e4b` | D: mapa mundial y regiones por tandas |
| `673f71a` | F: guía al día |
| `8f7ad7a` | Ajustes tras revisar lo anterior |

## 4. Inventario

| Función | Estado |
|---|---|
| Archivos con problemas (ver, exportar, recuperar) | Implementada, sin ver en Android |
| Favoritas de canciones (estrella en Deck, menú de la cola, playlist «★ Favoritas») | Implementada, sin ver en Android |
| Favoritas de skins (estrella y filtro) | Implementada, sin ver en Android |
| Mapa mundial (arrastrar, pellizcar, tocar país) con lista alternativa | Implementada, sin ver en Android |
| Más regiones de un país (hasta 2000 emisoras consultadas) | Parcial: el código usa tandas; no hay lista completa por país |
| Guía de 11 páginas actualizada | Implementada |
| Acceso a la música: persistente, temporal, sin permiso, perdido | Ya existía; sin cambios |
| Limpieza automática de permisos | Desactivada a propósito |
| Radio HTTP | **Bloqueada** (ver 10) |
| Pruebas instrumentadas en Android | Futuras (ver 17) |

## 5. Fallos corregidos

| Escenario | Causa | Solución | Prueba |
|---|---|---|---|
| Registro de restauración ilegible, sin salida | La pantalla no ofrecía ninguna | Archivar el registro con copia comprobada, con confirmación (ver §18) | `RescateTest` |
| Pendientes o favoritas apartados, sin acceso | Quedaban en almacenamiento privado | Listado y exportación a zip | `RescateTest` |
| Favoritas de radio parcialmente ilegibles, bloqueadas | Sin opción de recuperación | Elegir copia, principal o vacío viendo cuánto se perdería; se apartan los originales | `RescateTest` |
| Principal de radio ilegible y se escribía encima usando la copia | No se apartaba el original | Se aparta antes; si no se puede, no se escribe | `RescateTest` |
| Emisoras con identificador repetido desaparecían | Se reducían sin avisar | Duplicado exacto: uno; datos distintos: cuenta como pérdida y no se sobrescribe | `RescateTest` |
| Pedido hecho antes de conectar se perdía al destruirse la pantalla | La cola de pedidos era de la pantalla | Vive con el proceso y caduca a los 2 min | `PuertaColaTest` y `RescateTest` (caducidad) |
| Desde Ayuda el botón final decía «Empezar» y podía pedir notificaciones | No distinguía consulta | «Cerrar», sin pedir permiso | `ReglasPantallaTest` |
| El resumen de compilación no decía qué commit | No se anotaba | Anota commit y si había cambios sin confirmar | **Sin ejecutar (Windows)** |

Límite que sigue: los pedidos pendientes se pierden si Android mata el proceso. Con duplicados contiguos indistinguibles no se reconstruye historial.

## 6. Riesgos abiertos

| Riesgo | Gravedad | Consecuencia |
|---|---|---|
| Nada de lo nuevo se dibujó en Android | Media | Puede haber recortes, zonas táctiles chicas o un fallo al abrir esas pantallas |
| Gradle y lint no se ejecutaron sobre esta candidata | Media | Puede no compilar o dar un aviso de lint nuevo en tu Lenovo |
| Cabecera de Deck con un botón más | Baja | En pantalla angosta con letra grande puede apretarse |
| Renombrar «★ Favoritas» | Baja | La siguiente estrella crea otra lista; la renombrada se conserva |
| Mapa de 1:50 millones | Baja | Islas diminutas cuestan de tocar; Somalilandia, Chipre del Norte y dos territorios sin código ISO no se dibujan; no afirma fronteras |
| El mapa no es accesible con TalkBack | Baja | Para eso queda la lista |

## 7. Decisiones tomadas sin indicación expresa

- Las favoritas de canciones son una playlist normal, para heredar respaldo, reconexión y exportación.
- Quitar una favorita quita todas sus apariciones.
- Los pedidos pendientes caducan a los 2 minutos.
- La búsqueda de regiones se detiene en 2000 emisoras.
- La Antártida no se dibuja.
- Se añadió `Rescate` a la lista de fuentes de las pruebas de cableado.

## 8. Datos, respaldos y recuperación

- Sin migraciones. Nueva preferencia `skinsFavoritos` y, si marcas una canción, la lista «★ Favoritas»; ambas entran en el respaldo.
- Los respaldos anteriores se restauran igual. Por lectura de código, una compilación anterior aceptaría la preferencia nueva y la ignoraría (no probado con la 79).
- La recuperación nunca borra el único original. El zip de rescate es para conservar o revisar: **no** es un respaldo restaurable.

## 9. Permisos y dependencias

Ningún permiso ni dependencia nuevos. Se añade una pantalla interna (`RescateActivity`, no exportada) y el archivo `res/raw/mapa_paises.txt` (unos 670 KB), generado desde world-atlas 2.0.2, que redistribuye Natural Earth (dominio público). `tools/generar-mapa.js` lo reproduce; la app no usa esos paquetes.

## 10. Radio HTTP y formatos

Android permite excepciones de texto sin cifrar en un archivo fijo: por dominios escritos de antemano o para todos. No se pueden añadir en marcha los dominios de emisoras que elijas. Fuente: https://developer.android.com/privacy-and-security/security-config. Habilitar HTTP exigiría una excepción global, así que **no se activó** y sigue solo HTTPS. No se buscó rodearlo con conexiones propias.

Formatos comprobados con conexiones reales: **ninguno** en este encargo. La clasificación MP3/AAC/HLS/listas solo tiene pruebas con sustitutos.

## 11. Evidencia por nivel

| Nivel | Resultado |
|---|---|
| Lectura de código | Permisos, compatibilidad de ajustes, Play tras final o error |
| JVM (Linux) | 717 pruebas en 64 clases, sin fallos, mínimos cumplidos (tras §18) |
| Sustitutos | 14 de cableado; tipos de `main` y `test` sin errores contra `android.jar` 36 con androidx/Media3 simulados |
| Gradle, lint, compilación Android | No ejecutado: `dl.google.com` está bloqueado en este entorno |
| Emulador | No ejecutado: sin SDK, sin imágenes de sistema (mismo bloqueo) y sin virtualización (`/dev/kvm`) |
| Robolectric | No ejecutado |
| Conexiones reales | Ninguna a emisoras |
| POCO físico | Nada |

El emulador de «Mi Guardarropa» se ejecutó en tu Lenovo (consta en la documentación de ese repositorio), no en este entorno. De Kosmofonic solo hay un flujo antiguo de emulador en GitHub Actions.

## 12. Archivos modificados

Principal: `AndroidManifest.xml`, `BackupCore`, `CatalogoSkins`, `DeckVista`, `MainActivity`, `MapaMundi` (nuevo), `MapaVista` (nuevo), `OrdenesCola`, `PlaylistEditor`, `Playlists`, `RadioActivity`, `RadioDirectorio`, `RadioModelo`, `ReglasPantalla`, `Rescate` (nuevo), `RescateActivity` (nuevo), `SettingsActivity`, `SkinSelector`, `WelcomeActivity`, `res/raw/mapa_paises.txt`.
Pruebas: `BackupCoreTest`, `FavoritasTest`, `MapaMundiTest`, `ReglasPantallaTest`, `RescateTest`, `correr.sh`, `recursos.lock.json`.
Herramientas: `compilar.ps1`, `generar-mapa.js`.
Motor de audio, ecualizador, captura externa, visualizador, skins y firma: sin cambios.

## 13. Compilar en Windows

```
git fetch
git checkout experimental/barras-exp63
git pull
tools\comprobar.cmd
tools\compilar.cmd
```

## 14. Checklist físico

Es la sección H de `docs/instrucciones-manuales.md`.

## 15. Aceptación o rechazo

**Rechazar** si: no compila; lint marca errores nuevos; se pierde o cambia una lista, la cola, favoritas, ajustes o skin al actualizar; la app se cierra; radio → música no recupera la cola; o cambia el sonido.
**Aceptar** si: pasan los pasos P1 y P2 y lo de P3 no impide el uso diario. Los defectos visuales se anotan y corrigen aparte.

## 16. Para después de la aceptación

Pruebas instrumentadas; añadir a favoritas desde Mi música; optimizar avisos de asignaciones al dibujar con el informe de lint en la mano; revisar HTTP solo si cambia lo que Android permite.

## 17. Pruebas Android repetibles en tu Lenovo (propuesta, aún no escrita)

1. Android SDK con emulador y una imagen de la versión de Android de tu POCO, en un dispositivo virtual solo para pruebas.
2. Pruebas en `app/src/androidTest`: arranque, guía, Clásico ↔ Deck, rotación, listas, favoritas y respaldo/restauración con audio sintético.
3. Un script `tools\probar-android.cmd` que encienda el emulador, ejecute las pruebas y guarde informe y capturas en `salidas\`.
4. **Nunca contra tu POCO:** las pruebas conectadas de Gradle pueden desinstalar la app al terminar y borrar sus datos. El script debe exigir que el destino sea un emulador.

HyperOS, Bluetooth y la captura de otras apps seguirán necesitando tu teléfono.

## 18. Corrección del rescate (1 ene 2027, desde `269961f`)

Dos fallos del rescate, hallados en revisión de código:

- La pantalla anunciaba «Registro archivado» sin mirar el resultado de `Backup.recuperar()`.
- El archivado movía `previo`, `staging` y `merge` uno por uno; un fallo intermedio los dejaba repartidos.

Orden actual (`Rescate.archivarYConfirmar`), con la compuerta cerrada y sin respaldo ni restauración a la vez:

1. Copiar registro, `previo`, `staging` y `merge` a `restauracion/archivado-<fecha>.parcial`.
2. Comparar cada archivo (tamaño y SHA-256) y solo entonces quitar «.parcial».
3. Retirar las carpetas originales. El registro se queda.
4. Comprobar con el motor de restauración, que retira el registro ilegible cuando ya no hay restos.
5. Anunciar que terminó solo si la comprobación no falló y el registro desapareció. Si no, la compuerta sigue cerrada.

Reintentar crea otra carpeta de archivo; las anteriores no se tocan. No se afirma que se haya deshecho una restauración. Si el proceso muere después del paso 3, al abrir la app el motor retira el registro por su cuenta; la copia ya está completa.

Aparte, reproducido con una prueba: marcar como favorita una canción cuando «★ Favoritas» no tenía datos perdía el nombre y tamaño de la nueva. Corregido.

Pruebas: `RescateTest` (de 9 a 15: cierre simulado en 11 fases, error de escritura en las 6 previas a publicar, copia incompleta, borrado fallido por carpeta, comprobación fallida o que lanza, registro que no desaparece, repetición) y una en `FavoritasTest`.

Límites:

- Se fuerza a disco cada archivo, pero no las carpetas: un corte de energía justo entre publicar y retirar no está cubierto ni probado.
- El archivado necesita espacio para duplicar esos datos; si no alcanza, no quita nada.
- Un cierre a media copia deja una carpeta «.parcial» que ocupa espacio (sale en el zip de rescate).
- La pantalla y sus diálogos no se dibujaron en Android.

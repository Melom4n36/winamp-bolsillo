# Dictamen de candidata para compilar (Kosmofonic)

1 de enero de 2027

**Veredicto: lista para compilar.** Es decir: lista para intentar la compilación en la Lenovo. No está terminada ni apta para uso diario: no se ha compilado con Gradle ni probado en Android.

## 1. Estado del repositorio

| Dato | Valor |
|---|---|
| Rama | `experimental/barras-exp63` |
| SHA inicial | `25f4a718cad48ee2c520626513f250ac7f2b1d06` (igual al remoto, árbol limpio, sin commits posteriores) |
| SHA del código corregido | `81ed5c408643ea3900e89ed8617f0e08a9a9a79f` |
| SHA final | El commit de documentación encima del anterior (`git log -1`) |
| `main` | Sin tocar: `aa8e12be9a2d1b866b369a2a93d3dded097cc38f` |

La compilación 79 se hizo sobre `7f0321e` y no contiene favoritas, mapa ni rescate. Sus resultados no valen para esta candidata.

## 2. Qué revisé y qué quedó fuera

**Leído:** cambios desde `7f0321e`; radio (directorio, pantalla, modelo, almacén, paso música ↔ radio en el servicio y la cola); mapa; favoritas de canciones y skins; guía; Ajustes (entrada a rescate); resumen de compilación y control de lint de `compilar.ps1`.

**No revisé de nuevo:** interior de la restauración, reconexión, EQ, MilkDrop y captura. Los apoyan las pruebas existentes y que desde `7f0321e` no cambió ningún archivo nativo, asset ni de audio.

**Fuera por entorno:** aspecto visual, giro, letra grande, TalkBack y toda ejecución en Android.

## 3. Hallazgos confirmados y corregidos

| # | Problema y causa | Corrección | Prueba |
|---|---|---|---|
| 1 | **Mapa: un toque junto a una costa elegía el país vecino.** Fuera de un contorno se medía la distancia a la *caja* que envuelve cada país, que incluye mar y vecinos. Copenhague daba Suecia; Helsinki, Noruega; Luanda, RD del Congo; Puerto España, Venezuela. | Se mide la distancia al borde del contorno. | `MapaMundiTest`, 5 capitales con dos márgenes. Con 151 capitales y margen de toque: de 10 países equivocados a 5. |
| 2 | **Radio: al elegir una región, las páginas podían llegar medio vacías.** El servidor buscaba por fragmento («México» incluye «Estado de México») y la app descartaba después, así que podía decir que no hay emisoras y aun así ofrecer «Ver más». | Se envía `stateExact=true` cuando hay región. | `MapaMundiTest.una_region_elegida_se_pide_exacta` (revisa la petición, no el servidor). |

## 4. Mejoras puntuales

| Mejora | Por qué |
|---|---|
| Sintonizar ya no espera detrás de dos búsquedas lentas | La pantalla de radio tenía solo 2 hilos; una consulta puede tardar hasta 24 s. Sin prueba automática. |
| Aviso al renombrar «★ Favoritas» | Conserva sus canciones, pero la estrella crea una lista nueva. Prueba en `FavoritasTest`. |
| El aviso «estás en la radio» dice cómo volver desde Clásico | Nombraba «Volver a mi música», que en Clásico no está a la vista. |

## 5. Riesgos y limitaciones que quedan

| Riesgo | Impacto |
|---|---|
| Sin compilación Android ni lint | Puede fallar la compilación por algo que mis sustitutos no ven. Un error de lint **nuevo** detiene el script. |
| Radio Browser y transmisiones sin probar | La búsqueda o alguna emisora pueden fallar en uso real. |
| `stateExact` comprobado solo en el código público del servidor (copia de 2023) | Ahí la comparación ignora mayúsculas y acentos. Si una región que antes daba resultados sale vacía, avísame. |
| HTTP bloqueado | Las emisoras sin `https` no aparecen ni suenan. No lo cambié: es decisión tuya. |
| Mapa: Vaticano, Macao y Guayana Francesa no tienen contorno propio; Mónaco es un punto dentro de Francia; tocar Jerusalén da PS según los datos del mapa | Al tocar sale el país que los contiene. La lista sigue disponible. |
| Si falla «Ver más» o «Buscar más regiones», desaparece la fila «‹ Regiones» | El gesto atrás sigue funcionando. |
| Al volver de la radio con aleatorio activo, el orden aleatorio se vuelve a generar | La cola y la canción se conservan. |
| El mapa no es accesible con TalkBack | La lista es la alternativa. |
| El resumen de compilación no marca archivos sin seguimiento de Git | Un `.kt` suelto se compilaría sin aparecer. Revisa `git status` antes. |
| Las pruebas necesitan codificación UTF-8 en Linux | Con configuración POSIX, «★» se daña en nombres de archivo y falla una prueba. Windows y Android usan Unicode. |

## 6. Evidencia

| Nivel | Resultado |
|---|---|
| Lectura de código | Lo descrito en el §2 |
| Pruebas JVM | 720 en 64 clases, todas aprobadas, mínimos cumplidos |
| Cableado con sustitutos | 14 aprobadas |
| Tipos de `main` y `test` (`android.jar` real, Media3 en fuente, AndroidX sustituido) | Sin errores |
| Conexiones reales | Ninguna a Radio Browser ni a emisoras |
| Gradle, lint, Robolectric | No ejecutados (`dl.google.com` bloqueado por la red del entorno) |
| Compilación Android / APK | No |
| Emulador | No (no hay `/dev/kvm`) |
| POCO | No |

## 7. Radio Browser y transmisiones

* **Consultas reales:** ninguna. El proxy rechazó `all.api.radio-browser.info` y no lo rodeé.
* **Consultado:** la documentación oficial (por buscador) y el código público `segler-alex/radiobrowser-api-rust` (commit `e093fd9`, 2023).
* **Coincide:** descubrimiento de servidores por DNS, `User-Agent` propio, parámetros de `/json/stations/search` y conteo de clic por `stationuuid`.
* **Transmisiones:** ninguna reproducida. MP3, AAC, HLS y listas `.pls`/`.m3u` son lo que el código *intenta*, no compatibilidad comprobada.

## 8. Cómo compilar

En la carpeta donde ya compilas Kosmofonic:

```
git status
git fetch origin
git checkout experimental/barras-exp63
git pull --ff-only
git log -1 --format=%H
tools\comprobar.cmd
tools\compilar.cmd
```

* `git status` debe salir limpio; si no, mándamelo antes de seguir. No uses `reset` ni borres nada.
* No borres ni regeneres `app\lint-baseline.xml` ni `lint-baseline.meta.json`.
* Al final, `salidas\resumen-compilacion.json` debe traer en `commit` el mismo SHA y `cambios_sin_confirmar: false`.
* Estado esperado: `verificado`. Con `compilado_con_verificaciones_pendientes` (código 3) no lo des por bueno.

**Si falla, compárteme:** el texto de la consola, `salidas\resumen-compilacion.json` y, si es lint, `app\build\reports\lint-results-experimental.html`.

## 9. Checklist en el POCO

Respalda primero e instala **encima** de Kosmofonic EXP. Nunca desinstales.

**P1: datos (imprescindible)**
1. Ajustes → Respaldar. Instala. Siguen listas, favoritos, skin, ajustes, cola y posición; la guía no sale sola.
2. Restaura ese respaldo y lee los avisos. Comprueba «★ Favoritas» y las skins marcadas.
3. Ajustes → Archivos con problemas: lo normal es que no haya nada. Si hay algo, no elijas nada y manda captura.

**P2: reproducción y radio ↔ música (imprescindible)**

4. Canción local: notificación, Bluetooth, pantalla apagada, cerrar y volver.
5. Cola a media canción, con una repetida → radio → Mi música: mismo orden, canción y posición, en pausa.
6. Igual, cerrando la app desde recientes con la radio sonando.
7. Toca una emisora y enseguida «Mi música»: la emisora no debe entrar después.

**P3: radio y mapa**

8. Buscar por nombre, género e idioma; México → región; «Ver más»; favorita y recientes; tres emisoras.
9. Modo avión: aviso, vuelve la red, Play reintenta.
10. Mapa: zoom, arrastre, giro; toca México y una costa (Copenhague, Helsinki).

**P4: pantallas**

11. Estrella en Deck y en la cola; añadir, quitar, renombrar la lista.
12. Selector de skins: marcar dos, filtro Favoritas, importadas.
13. Deck ↔ Clásico sin cambiar canción ni skin. Mira que la fila superior de Deck quepa con letra grande.
14. Guía desde Ayuda y una pasada con TalkBack.

**P5: sonido y captura (imprescindible)**

15. EQ ON, un preset, MilkDrop.
16. «Otra app» con YouTube y con Spotify (señal parcial esperada); Detener.

Las pruebas JVM no sustituyen los bloques P1, P2 y P5.

# Presets del ecualizador de Kosmofonic

Sustituyen a las curvas derivadas de Winamp/XMMS. Parten de la compilación 74. No cambian los filtros, la protección contra recorte ni los ajustes manuales. **Hay que volver a elegir el preset**: las ganancias guardadas no cambian solas.

![Curvas antes y ahora](calibracion-eq-curvas.png)

## Intención y medidas

Zonas: media en dB a 48 kHz en graves 40–100, medio-graves 100–400, voces 400–2k, presencia 2–5k y agudos 5–16k Hz. Volumen: estimación con ruido rosa y filtro K, respecto a Plano.

| Preset | Intención | Graves | Medio-graves | Voces | Presencia | Agudos | Volumen |
|---|---|---|---|---|---|---|---|
| Plano | Referencia neutra: bandas y preamp en 0. | +0.0 | +0.0 | +0.0 | +0.0 | +0.0 | +0.0 |
| Clásica | Cuerpo suave abajo y agudos recogidos. | +1.0 | +1.0 | +0.0 | -1.1 | -4.3 | -1.0 |
| Club | Medios llenos, como sala pequeña: menos extremos. | -0.9 | +2.9 | +2.9 | -0.9 | -2.9 | +0.6 |
| Dance | Pegada en 100–400 Hz, voces atrás, algo de brillo. | +2.0 | +4.1 | -2.3 | -1.1 | +1.9 | +1.3 |
| Bajos completos | Graves protagonistas; lo demás baja un poco. | +3.9 | +2.2 | -1.5 | -2.0 | -2.3 | -0.5 |
| Bajos y agudos | Forma en V: extremos arriba, voces atrás. | +3.4 | -0.9 | -3.4 | -0.4 | +3.4 | +1.3 |
| Agudos completos | Brillo y detalle; graves muy recogidos. | -4.3 | -4.9 | -2.3 | +1.2 | +3.7 | +1.3 |
| Audífonos | Graves presentes y 3 kHz contenido para cansar menos. | +2.9 | +1.1 | -0.1 | -3.3 | +0.9 | +0.4 |
| En vivo | Voces e instrumentos al frente, graves y brillo recogidos. | -3.9 | -0.5 | +3.4 | +1.0 | -2.4 | +0.6 |
| Fiesta | Graves y brillo con voces algo atrás. | +2.4 | +1.4 | -2.4 | -0.6 | +2.9 | +1.3 |
| Pop | Presencia de voz; medio-graves limpios. | -1.4 | -2.8 | +1.1 | +3.4 | +0.2 | +1.3 |
| Reggae | Bajo profundo, medios vaciados, agudos apagados. | +3.9 | -0.9 | -2.9 | +1.3 | -2.4 | -0.2 |
| Rock | Golpe abajo, medios recortados y ataque en 3–6 kHz. | +2.0 | -0.1 | -2.8 | +3.2 | +0.6 | +1.2 |
| Ska | Bajo ligero; metales y guitarra rítmica al frente. | -4.2 | -3.4 | -0.4 | +3.0 | +2.1 | +1.3 |
| Suave | Sin aspereza: baja presencia y agudos, graves intactos. | +0.0 | +0.1 | +0.4 | -3.8 | -2.5 | -1.3 |
| Rock suave | Calidez en medio-graves, presencia contenida. | +0.1 | +2.9 | +0.0 | -1.9 | +0.4 | +0.5 |
| Techno | Subgrave y brillo, medios y presencia hundidos. | +3.5 | -1.8 | -2.1 | -2.7 | +3.1 | +0.9 |

## Ganancias por banda (60 · 170 · 310 · 600 · 1k · 3k · 6k · 12k · 14k · 16k)

| Preset | Compilación 74 | Ahora |
|---|---|---|
| Plano | 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 | 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 |
| Clásica | 0 · 0 · 0 · 0 · 0.1 · -0.1 · -2.3 · -1.8 · -1.4 · -1.6 | 1.2 · 1.1 · 0.6 · 0.1 · -0.1 · 0 · -3.7 · -3.1 · -1.8 · -2.8 |
| Club | -0.1 · 0 · 2.1 · 1.6 · 1.8 · 2.1 · 1 · 0.1 · -0.1 · 0 | -1.8 · 1.8 · 3.5 · 3.3 · 2 · -0.8 · -2 · -2.1 · -2 · -1.8 |
| Dance | 4.1 · 2.6 · 0.6 · 0 · -0.3 · -1.9 · -2.5 · -1.9 · -0.2 · 0.4 | 2 · 4.8 · 3.7 · -2 · -4.1 · -1.5 · 0.7 · 1.6 · 1.8 · 1.7 |
| Bajos completos | -2.7 · 2.6 · 3 · 1.6 · 0.1 · -1.3 · -2.7 · -2.5 · -2 · -1.9 | 5.2 · 2.9 · 0.8 · -1.1 · -2 · -1.9 · -1.8 · -1.5 · -1.3 · -1.1 |
| Bajos y agudos | 3.1 · 2.1 · 0 · -2 · -1.5 · 0.4 · 2.7 · 2.7 · 2.1 · 2.1 | 4.9 · 0.4 · -2.3 · -3.4 · -3 · -1.2 · 2.1 · 2.9 · 2.4 · 2.2 |
| Agudos completos | -4.1 · -3.4 · -2.7 · -1.3 · 1.4 · 3.9 · 4 · 3 · 2.1 · 2 | -5.3 · -4.2 · -4 · -2.7 · -0.9 · 0.9 · 2.4 · 2.7 · 2.5 · 2.2 |
| Audífonos | 2.4 · 3.7 · 1.5 · -0.9 · -0.9 · 0.4 · 1.7 · 2.2 · 2.1 · 2.2 | 4 · 1 · 0.3 · 1 · -0.4 · -4.4 · -1.5 · 1.4 · 2.4 · 2.5 |
| En vivo | -1.9 · -0.3 · 1.2 · 1.5 · 1.9 · 2.1 · 1.3 · 0.6 · 0.4 · 0.4 | -5.4 · -1.9 · 1 · 3.3 · 3.5 · 1.5 · -0.9 · -2.1 · -2.3 · -2.2 |
| Fiesta | 3.2 · 2.5 · 0 · -0.2 · 0 · 0 · -0.1 · -0.1 · 1 · 1.6 | 3.1 · 2.4 · 0.4 · -2.3 · -3 · -1.1 · 1.2 · 2.4 · 2.6 · 2.4 |
| Pop | -0.5 · 1.3 · 2.1 · 2.2 · 1.6 · 0.2 · -0.8 · -0.6 · -0.3 · -0.2 | -1.5 · -3 · -2.4 · 0 · 2.2 · 4.2 · 1.7 · -0.5 · -1.3 · -1.4 |
| Reggae | 0 · 0.1 · -0.2 · -1.5 · 0.2 · 2.2 · 2 · 0.3 · -0.1 · -0.1 | 5.7 · 0.7 · -2.8 · -3.8 · -2.1 · 2.5 · -0.1 · -2.3 · -2.7 · -2.6 |
| Rock | 3.4 · 1.9 · -1.7 · -2.4 · -0.7 · 1.3 · 3 · 2.7 · 2 · 1.9 | 2.7 · 1.4 · -1.2 · -4.1 · -2.6 · 4.2 · 2.5 · -0.2 · -1.3 · -1.5 |
| Ska | -1.1 · -1.6 · -1.2 · -0.1 · 1.5 · 2.1 · 2.9 · 2.4 · 1.8 · 1.7 | -5.4 · -3.5 · -2.1 · -1.2 · 0.5 · 3.4 · 2.5 · 1.1 · 0.5 · 0.2 |
| Suave | 1.9 · 0.7 · 0 · -0.8 · 0.1 · 1.4 · 2.6 · 2.3 · 1.9 · 2.1 | 0.1 · -0.4 · 0.3 · 1.6 · 0.3 · -4.3 · -3.2 · -1.3 · -0.4 · -0.1 |
| Rock suave | 1.7 · 1.4 · 0.7 · 0.1 · -1.5 · -2.1 · -1.1 · -0.3 · 0.7 · 1.6 | -0.4 · 2.8 · 3 · 0.7 · -1.2 · -2.5 · -0.8 · 0.7 · 1.2 · 1.3 |
| Techno | 3.4 · 2.1 · -0.1 · -1.6 · -1.5 · -0.1 · 2.6 · 2.4 · 1.7 · 1.5 | 5.4 · -1.3 · -3 · -1.1 · -1.5 · -4.7 · 1.9 · 3.1 · 2.2 · 2.3 |

## Bajos completos

La referencia propuesta [4.8, 3.6, 1.4, 0, 0, −0.4, −0.8, −0.5, −0.5, −0.5] se comprobó: +5.11 dB a 60 Hz. La versión elegida da +5.4 dB a 60 Hz y baja más voces, presencia y agudos (mayor contraste, con menor volumen estimado: −0.5 frente a +0.6 dB). A 170 Hz queda algo por debajo (+3.4 frente a +4.3 dB).

## Protección con señal fuerte (sintética)

Ruido y golpes graves, pico −1 dBFS, RMS −11 dB. Reducción media de la protección por preset: entre 0 y 0.94 dB (máximo instantáneo 2.3 dB, Bajos completos). Es más que en la compilación 74 (hasta 0.55 dB), porque las curvas son más marcadas. Con otra música puede ser distinto.

## Límites

Las curvas y las intenciones son decisiones de diseño, sin prueba de escucha. No miden altavoz, audífonos, efectos del teléfono ni true-peak. El volumen estimado no garantiza igualdad con una canción concreta. La gráfica de la skin dibuja los controles, no la respuesta.

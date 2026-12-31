# Calibración de los presets del ecualizador (dic 2026)

**Causa.** Diez filtros «peaking» en cascada (Q = 1.41) con bandas muy juntas (12, 14 y 16 kHz sobre todo): sus dB se suman. Los presets clásicos, con varios controles vecinos entre +9 y +12 dB, daban hasta +27 dB. No se cambió ningún filtro, Q ni frecuencia: un perfil manual guardado suena igual que antes.

**Diseño.** La respuesta conjunta sigue aproximadamente 5/12 de la forma original, interpolada en frecuencia logarítmica, ajustada por mínimos cuadrados a 44.1 y 48 kHz. Objetivo: entre −6 y +6 dB de 20 Hz a 20 kHz. Es una decisión de diseño, no una norma de buen sonido. Sin ganancia uniforme añadida ni margen fijo.

**Referencia neutra para comparar:** preset «Plano» (bandas y preamp en 0), balance al centro y ReplayGain apagado; anotar los efectos externos del teléfono.

**Las ganancias ya guardadas no se cambian solas:** hay que volver a elegir el preset.

## Máximo / mínimo en dB (Hz)

Calculado con los coeficientes en Python; `CalibracionPresetsTest` lo comprueba pasando señal por `CadenaEq`.

| Preset | Antes 44.1 | Ahora 44.1 | Antes 48 | Ahora 48 |
|---|---|---|---|---|
| Plano | +0.0 (20) / +0.0 (20) | +0.0 (20) / +0.0 (20) | +0.0 (20) / +0.0 (20) | +0.0 (20) / +0.0 (20) |
| Clásica | -0.0 (20) / -16.6 (14086) | +0.1 (949) / -3.4 (13398) | -0.0 (20) / -17.9 (14208) | +0.1 (947) / -3.7 (13514) |
| Club | +9.6 (319) / +0.0 (20000) | +2.6 (622) / -0.0 (56) | +9.6 (319) / +0.0 (20) | +2.6 (622) / -0.0 (56) |
| Dance | +10.2 (61) / -8.9 (5971) | +4.3 (60) / -3.0 (5950) | +10.2 (61) / -9.0 (5981) | +4.3 (60) / -3.0 (5950) |
| Bajos completos | +13.1 (305) / -23.3 (13916) | +3.9 (304) / -4.7 (13260) | +13.1 (305) / -24.9 (13941) | +3.9 (304) / -5.0 (13375) |
| Bajos y agudos | +25.0 (13941) / -8.4 (626) | +5.0 (13283) / -2.4 (637) | +26.6 (13965) / -8.4 (626) | +5.3 (13398) / -2.4 (637) |
| Agudos completos | +25.9 (13845) / -13.1 (175) | +5.3 (12854) / -4.4 (61) | +27.6 (13869) / -13.1 (175) | +5.7 (13010) / -4.4 (61) |
| Audífonos | +23.9 (14013) / -2.7 (931) | +4.6 (13797) / -1.0 (951) | +25.4 (14061) / -2.7 (930) | +4.9 (13869) / -1.0 (951) |
| En vivo | +8.3 (628) / -4.7 (60) | +2.6 (952) / -1.9 (60) | +8.3 (628) / -4.7 (60) | +2.6 (952) / -1.9 (60) |
| Fiesta | +11.5 (15041) / +0.1 (1779) | +3.4 (61) / -0.1 (652) | +12.3 (15015) / +0.1 (1690) | +3.4 (61) / -0.1 (652) |
| Pop | +11.5 (603) / -4.1 (12921) | +3.2 (604) / -0.9 (12417) | +11.5 (603) / -4.3 (13100) | +3.2 (604) / -0.9 (12503) |
| Reggae | +7.5 (5858) / -5.4 (597) | +2.5 (3082) / -1.4 (590) | +7.5 (5848) / -5.4 (597) | +2.5 (3087) / -1.4 (590) |
| Rock | +23.9 (13869) / -9.7 (601) | +4.8 (13055) / -2.8 (597) | +25.4 (13892) / -9.7 (601) | +5.2 (13214) / -2.8 (597) |
| Ska | +22.2 (13892) / -5.9 (175) | +4.4 (13055) / -2.0 (174) | +23.6 (13892) / -5.9 (175) | +4.6 (13191) / -2.0 (174) |
| Suave | +23.3 (13989) / -2.2 (598) | +4.5 (13514) / -0.7 (596) | +24.8 (14061) / -2.2 (598) | +4.8 (13608) / -0.7 (596) |
| Rock suave | +10.0 (15868) / -6.3 (3024) | +1.9 (15814) / -2.4 (3024) | +10.1 (15841) / -6.3 (3018) | +1.9 (15759) / -2.4 (3024) |
| Techno | +20.1 (13797) / -6.9 (640) | +4.2 (12943) / -2.0 (651) | +21.4 (13821) / -6.9 (640) | +4.4 (13078) / -2.0 (651) |

## Valores de las bandas (dB)

Bandas: 60, 170, 310, 600, 1k, 3k, 6k, 12k, 14k, 16k Hz.

| Preset | Antes | Ahora |
|---|---|---|
| Plano | 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 | 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 · 0 |
| Clásica | 0 · 0 · 0 · 0 · 0 · 0 · -7.2 · -7.2 · -7.2 · -9.6 | 0 · 0 · 0 · 0 · 0.1 · -0.1 · -2.3 · -1.8 · -1.4 · -1.6 |
| Club | 0 · 0 · 8 · 5.6 · 5.6 · 5.6 · 3.2 · 0 · 0 · 0 | -0.1 · 0 · 2.1 · 1.6 · 1.8 · 2.1 · 1 · 0.1 · -0.1 · 0 |
| Dance | 9.6 · 7.2 · 2.4 · 0 · 0 · -5.6 · -7.2 · -7.2 · 0 · 0 | 4.1 · 2.6 · 0.6 · 0 · -0.3 · -1.9 · -2.5 · -1.9 · -0.2 · 0.4 |
| Bajos completos | -8 · 9.6 · 9.6 · 5.6 · 1.6 · -4 · -8 · -10.4 · -11.2 · -11.2 | -2.7 · 2.6 · 3 · 1.6 · 0.1 · -1.3 · -2.7 · -2.5 · -2 · -1.9 |
| Bajos y agudos | 7.2 · 5.6 · 0 · -7.2 · -4.8 · 1.6 · 8 · 11.2 · 12 · 12 | 3.1 · 2.1 · 0 · -2 · -1.5 · 0.4 · 2.7 · 2.7 · 2.1 · 2.1 |
| Agudos completos | -9.6 · -9.6 · -9.6 · -4 · 2.4 · 11.2 · 12 · 12 · 12 · 12 | -4.1 · -3.4 · -2.7 · -1.3 · 1.4 · 3.9 · 4 · 3 · 2.1 · 2 |
| Audífonos | 4.8 · 11.2 · 5.6 · -3.2 · -2.4 · 1.6 · 4.8 · 9.6 · 12 · 12 | 2.4 · 3.7 · 1.5 · -0.9 · -0.9 · 0.4 · 1.7 · 2.2 · 2.1 · 2.2 |
| En vivo | -4.8 · 0 · 4 · 5.6 · 5.6 · 5.6 · 4 · 2.4 · 2.4 · 2.4 | -1.9 · -0.3 · 1.2 · 1.5 · 1.9 · 2.1 · 1.3 · 0.6 · 0.4 · 0.4 |
| Fiesta | 7.2 · 7.2 · 0 · 0 · 0 · 0 · 0 · 0 · 7.2 · 7.2 | 3.2 · 2.5 · 0 · -0.2 · 0 · 0 · -0.1 · -0.1 · 1 · 1.6 |
| Pop | -1.6 · 4.8 · 7.2 · 8 · 5.6 · 0 · -2.4 · -2.4 · -1.6 · -1.6 | -0.5 · 1.3 · 2.1 · 2.2 · 1.6 · 0.2 · -0.8 · -0.6 · -0.3 · -0.2 |
| Reggae | 0 · 0 · 0 · -5.6 · 0 · 6.4 · 6.4 · 0 · 0 · 0 | 0 · 0.1 · -0.2 · -1.5 · 0.2 · 2.2 · 2 · 0.3 · -0.1 · -0.1 |
| Rock | 8 · 4.8 · -5.6 · -8 · -3.2 · 4 · 8.8 · 11.2 · 11.2 · 11.2 | 3.4 · 1.9 · -1.7 · -2.4 · -0.7 · 1.3 · 3 · 2.7 · 2 · 1.9 |
| Ska | -2.4 · -4.8 · -4 · 0 · 4 · 5.6 · 8.8 · 9.6 · 11.2 · 9.6 | -1.1 · -1.6 · -1.2 · -0.1 · 1.5 · 2.1 · 2.9 · 2.4 · 1.8 · 1.7 |
| Suave | 4.8 · 1.6 · 0 · -2.4 · 0 · 4 · 8 · 9.6 · 11.2 · 12 | 1.9 · 0.7 · 0 · -0.8 · 0.1 · 1.4 · 2.6 · 2.3 · 1.9 · 2.1 |
| Rock suave | 4 · 4 · 2.4 · 0 · -4 · -5.6 · -3.2 · 0 · 2.4 · 8.8 | 1.7 · 1.4 · 0.7 · 0.1 · -1.5 · -2.1 · -1.1 · -0.3 · 0.7 · 1.6 |
| Techno | 8 · 5.6 · 0 · -5.6 · -4.8 · 0 · 8 · 9.6 · 9.6 · 8.8 | 3.4 · 2.1 · -0.1 · -1.6 · -1.5 · -0.1 · 2.6 · 2.4 · 1.7 · 1.5 |

## Protección con señal fuerte (sintética)

Ruido y golpes graves con saturación suave, pico −1 dBFS. Con RMS −11 dB, reducción media de la protección: antes 3.0 a 11.9 dB en seis presets medidos; ahora como máximo 0.55 dB en los 17 (máximo instantáneo 1.66 dB, Dance). Por eso no se añadió margen fijo. Con otra música puede ser distinto.

## Límites

Nada de esto se ha escuchado ni compilado en Android. No mide altavoz, audífonos, efectos del teléfono ni true-peak. La gráfica de la skin sigue siendo un dibujo de los controles, no una medición.

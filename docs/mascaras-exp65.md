# Ajustes visuales EXP 65

Aplicación limitada por nombre de archivo y SHA-256 exacto de seis archivos empaquetados. Si cambian los bytes, se conserva el comportamiento anterior. No se modifica ningún .wsz ni se aplica region.txt globalmente.

Las tres máscaras PNG RGBA de 1100×464 proceden de los main.webp 4x y las regiones Normal de los archivos originales. Para cada píxel de color casi blanco (mínimo RGB >= 225) fuera de la unión aproximada de los polígonos de la región: opaco hasta 225, transición lineal hasta 250 y transparente a partir de 250. Se protegieron los píxeles que difieren más de 8 unidades por canal de los sprites titlebar, cbuttons y shufrep en sus estados normal/pulsado y activo/inactivo, frente al fondo original. Conservan los demás píxeles totalmente opacos. Se aplican a la salida compuesta en una capa aislada DST_IN, no a los recursos originales ni al lienzo del visualizador.

En SimCity y Cold-Pak se usan las zonas originales de MAIN como fondo de shuffle/repeat; una línea indica activación o pulsación. En Starfleet dos líneas azules señalan EQ y PL sin sustituir sus sprites. Las zonas de toque no cambian. Las máscaras y ajustes son candidatos pendientes de prueba en Android; el antialias, los estados y su contraste requieren comprobación real. Si falta una máscara válida, se conserva el dibujo rectangular anterior.

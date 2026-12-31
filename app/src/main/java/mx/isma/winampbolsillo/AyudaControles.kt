package mx.isma.winampbolsillo

import java.util.Locale

/**
 * Ayudas visuales propias de Kosmofonic para skins cuyo arte no deja reconocer EQ, PL, ON, PRESETS o su estado.
 * Se dibujan encima, en la ventana; los .wsz no se modifican. Igual que [AjusteSkin], solo se aplican a la copia
 * empaquetada exacta (nombre y SHA-256): una skin importada o editada con el mismo nombre se ve tal cual es.
 * La justificación de cada una está en docs/auditoria-eq.md.
 */
object AyudaControles {
    /** Cómo se rotula ON o PRESETS: debajo del dibujo original, o en una placa que lo cubre. */
    enum class Etiqueta { NINGUNA, DEBAJO, ENCIMA, LEYENDA }

    enum class Principal {
        NADA,
        CHIPS,             // rótulos EQ y PL sobre los botones
        TEXTO_SI_APAGADO,  // solo texto cuando el botón apagado queda vacío
        CHIP_PL_ACTIVO,    // PL pierde su rótulo al activarse
        SUBRAYADO,         // activo e inactivo eran casi iguales
    }

    /** Copia un recorte de una hoja de la propia skin sobre la ventana del ecualizador (antes de gráfica y controles). */
    data class Parche(
        val hoja: String, val sx: Int, val sy: Int, val ancho: Int, val alto: Int, val dx: Int, val dy: Int,
        val aclarar: Boolean = false, // solo pasan los puntos más claros que el fondo (letras sin su recuadro)
        val alfa: Int = 255,          // mezcla con lo ya dibujado, para fundir dos tonos
    )

    data class Ayuda(
        val on: Etiqueta = Etiqueta.NINGUNA,
        val presets: Etiqueta = Etiqueta.NINGUNA,
        val grafica: Boolean = false,  // panel oscuro para que la curva se vea
        val guias: Boolean = false,    // carril de cada deslizador
        val marcas: Boolean = false,   // posición de cada deslizador
        val bandas: Boolean = false,   // frecuencias bajo los deslizadores
        val tira: Boolean = false,     // franja continua detrás de las frecuencias
        val aro: Boolean = false,      // contorno redondo sobre la perilla original
        val topes: Boolean = false,    // inicio, centro y final del recorrido, en puntos
        val curva: Boolean = false,    // curva en el color de acento, sin panel
        val teclas: Boolean = false,   // atenúa las teclas decorativas y resalta la tecla que se mueve
        val calma: Boolean = false,    // atenúa la textura de la columna y contornea la perilla
        val ledPropio: Boolean = false, // la luz de ON usa el color de acento de la skin
        val parches: List<Parche> = emptyList(), // arte cortado que se tapa o se repone
        val carrilLimpio: Boolean = false, // VGACHIP: pistas sin los chips dibujados, con marca de 0 dB
        val principal: Principal = Principal.NADA,
        val acento: Int,
        val fondo: Int,
    )

    // Arriba del ecualizador del Pip-Boy, «VAULT-TEC» y su emblema vienen cortados por la mitad en el arte. Se repone
    // el fondo de la barra de título columna a columna, con sus mismas zonas limpias (planas en el centro y oscurecidas
    // hacia el borde), y encima solo las letras del rótulo completo que la skin dibuja en su ventana principal.
    private fun columnaTitulo(sx: Int, dx: Int) = Parche("eqmain.bmp", sx, 134, 1, 12, dx, 0)

    private fun planoTitulo(desde: Int, hasta: Int, alto: Int) =
        (desde until hasta step 8).map { Parche("eqmain.bmp", 164, 134, minOf(8, hasta - it), alto, it, 0) }

    private val PARCHES_PIPBOY: List<Parche> = buildList {
        for (x in 20 until 32) add(columnaTitulo(250 - (x - 20), x))            // borde oscurecido
        listOf(238, 237, 237, 236).forEachIndexed { i, sx -> add(columnaTitulo(sx, 32 + i)) }
        // Entre el borde (x=236) y el plano (x=164) no hay columna intermedia: se funde la primera sobre el segundo.
        addAll(planoTitulo(36, 127, 12))
        for (i in 0 until 12) add(columnaTitulo(236, 36 + i).copy(alfa = 255 * (12 - i) / 13))
        add(Parche("main.bmp", 20, 41, 88, 12, 20, 0, aclarar = true))
        addAll(planoTitulo(180, 236, 13))                                        // emblema cortado
        for (i in 0 until 12) add(Parche("eqmain.bmp", 236, 134, 1, 13, 224 + i, 0, alfa = 255 * (i + 1) / 13))
    }

    // hp49g: la leyenda «ANS →NUM» de la tecla ENTER se cambia por «PRESETS», sin tapar la tecla.
    private val PARCHES_HP49G: List<Parche> =
        (224 until 254 step 2).map { Parche("eqmain.bmp", 220, 142, 2, 6, it, 8) }

    private data class Entrada(val firma: String, val ayuda: Ayuda)

    private val entradas: Map<String, Entrada> = mapOf(
        "cold-pak.wsz" to Entrada(
            "63d13e8bb8d0f4253453d05be7e04a83f792fe2ad13e77832bfd643e26c6c785",
            Ayuda(on = Etiqueta.ENCIMA, presets = Etiqueta.ENCIMA, grafica = true, guias = true, aro = true, bandas = true, acento = 0xFF7FD8FF.toInt(), fondo = 0xFF0E2444.toInt()),
        ),
        "commander_keen_4.wsz" to Entrada(
            "79d8c0709fa278a0bab1543c025cf4dace9e625a4769073d1d87ba3dc4ac4cb4",
            Ayuda(topes = true, curva = true, acento = 0xFF0A1A70.toInt(), fondo = 0xFF0A1440.toInt()),
        ),
        "elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv.wsz" to Entrada(
            "6c29a84dba500b079f848b0ebbb50a5cc76d796285753cfa6b31b3f6a00a92de",
            Ayuda(on = Etiqueta.DEBAJO, grafica = true, principal = Principal.CHIPS, parches = listOf(Parche("eqmain.bmp", 86, 94, 106, 6, 86, 110)), acento = 0xFFE8B860.toInt(), fondo = 0xFF3A2414.toInt()),
        ),
        "fallout_pip-boy_3000_amber_v4.wsz" to Entrada(
            "2973a58567c27b16627e815840cd96299faf7a59ce94f15fba07a89f0b153ca5",
            Ayuda(principal = Principal.CHIPS, parches = PARCHES_PIPBOY, acento = 0xFFFFC24A.toInt(), fondo = 0xFF1E1603.toInt()),
        ),
        "fallout_pip-boy_3000_green_v4.wsz" to Entrada(
            "68382d02d8f7e74885375d366c14c1627b7a841d944e670fc51d168212ff8f30",
            Ayuda(principal = Principal.CHIPS, parches = PARCHES_PIPBOY, acento = 0xFF4DFF4D.toInt(), fondo = 0xFF031503.toInt()),
        ),
        "giltamp_1a.wsz" to Entrada(
            "7eb2e1164dc9d96a4327feb5c526bdb320c9af7ec6b3a0c09afc52a2a6688027",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFD4EC7A.toInt(), fondo = 0xFF34331F.toInt()),
        ),
        "hpcalc_hp49g.wsz" to Entrada(
            "26666ad6ec7f851935020c9d7fce78825d17a3c08d285d01ddb8b14647b84c84",
            Ayuda(presets = Etiqueta.LEYENDA, parches = PARCHES_HP49G, teclas = true, acento = 0xFF6A5AE0.toInt(), fondo = 0xFF262C62.toInt()),
        ),
        "kirby_amp.wsz" to Entrada(
            "a57db6f743627f11f429d752dcb04f45c9d41c38c33a66775b336dacf246b35c",
            Ayuda(grafica = true, acento = 0xFFFFFFFF.toInt(), fondo = 0xFF2A2A36.toInt()),
        ),
        "major_tom_remix.wsz" to Entrada(
            "be16e635015f25b38bc551af40b034bf1c2828035a07b71fac76f3debb9f71bb",
            Ayuda(marcas = true, acento = 0xFFFF5A3A.toInt(), fondo = 0xFF161616.toInt()),
        ),
        "mario-anniversary.wsz" to Entrada(
            "9a016440e8c146b16396b2990db1a18a0949d81c4b723f8a29eae8a10a5f1a87",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFFFD83A.toInt(), fondo = 0xFF14100A.toInt()),
        ),
        "marioamp_dx.wsz" to Entrada(
            "403e6c6f233fa829f88b4edf32186c26af99aa12b21c24aa52c294b4710f2bf4",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFFFD83A.toInt(), fondo = 0xFF14100A.toInt()),
        ),
        "metacon_v1_2.wsz" to Entrada(
            "d9e0173a9e74d3740cd2d0ddab0f73e62b40dfba9963b4b4f74ef615c77aba3b",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFF9CE86A.toInt(), fondo = 0xFF15100C.toInt()),
        ),
        "microchip_2.wsz" to Entrada(
            "58f3ee76055e56a8e990bf8b4030d30efb468f9db3d69c448319812bec6f9308",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, principal = Principal.CHIPS, acento = 0xFFFFE14A.toInt(), fondo = 0xFF05231A.toInt()),
        ),
        "music-forever.wsz" to Entrada(
            "8b7ab24d755ff677fbe4c93be8513874e5d9a1aea51b2f8857200b33f85347cd",
            Ayuda(presets = Etiqueta.DEBAJO, grafica = true, acento = 0xFFE4D0FF.toInt(), fondo = 0xFF36264F.toInt()),
        ),
        "musicmatch.wsz" to Entrada(
            "77b4f06b3e5bca5cbd303b8ef1ef6876b10782f446d955e20a8d8445a1339552",
            Ayuda(principal = Principal.SUBRAYADO, acento = 0xFF1240B0.toInt(), fondo = 0xFFFFFFFF.toInt()),
        ),
        "necromech.wsz" to Entrada(
            "d037240cbaa340a5cb63e8475c3b14fb9af0fee8832655a673ebda019e2e9711",
            Ayuda(on = Etiqueta.ENCIMA, presets = Etiqueta.ENCIMA, grafica = true, bandas = true, calma = true, acento = 0xFFE3A8D8.toInt(), fondo = 0xFF22101E.toInt()),
        ),
        "new_idea_3_-_alien_metalloid_.wsz" to Entrada(
            "631610947a3de7bfeaef19a18190bd1a96389410ca865132465b16d040af8cd2",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, principal = Principal.CHIPS, acento = 0xFF66FF66.toInt(), fondo = 0xFF101314.toInt()),
        ),
        "playstation-amp.wsz" to Entrada(
            "f2f59de66d87ef9e2ba716721f6690c50671d8820b105527ce868ff2ba44c543",
            Ayuda(on = Etiqueta.DEBAJO, acento = 0xFFFF7A7A.toInt(), fondo = 0xFF26262C.toInt()),
        ),
        "radar_amp.wsz" to Entrada(
            "8d1a054a364b9c477b0b4914af979a8c85a98eef0f35aea7713e6589764695ed",
            Ayuda(principal = Principal.TEXTO_SI_APAGADO, acento = 0xFF00FF00.toInt(), fondo = 0xFF001000.toInt()),
        ),
        // Sus botones originales dicen EQ y PL, pero abiertos y cerrados se ven iguales: la línea cambia a ámbar.
        "sfcommandskin.wsz" to Entrada(
            "f766154ea6dd7850bbb688387e85d4bca096b669b00b9deaf96792eec290010d",
            Ayuda(principal = Principal.SUBRAYADO, acento = 0xFFFFC24A.toInt(), fondo = 0xFF0A0A1A.toInt()),
        ),
        "soundlair_v1_21.wsz" to Entrada(
            "46bb925dbf5ac030332491d1d000d8bb0b8743eeb4c3a15c57b9f564451a81b1",
            Ayuda(on = Etiqueta.ENCIMA, presets = Etiqueta.ENCIMA, grafica = true, marcas = true, ledPropio = true, principal = Principal.CHIPS, acento = 0xFF5CC424.toInt(), fondo = 0xFF1C0C06.toInt()),
        ),
        "super_mario_bros_3.wsz" to Entrada(
            "b266b52ff464e6e6f5c9ff588aa5339d5e525db1ac92c3c62a306229533b74fc",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFFF9A3A.toInt(), fondo = 0xFF101010.toInt()),
        ),
        "super_mario_land.wsz" to Entrada(
            "541f7bebfff7971e5c21567f1bd6b0122019a6d2fc1a612a730a5d05b5e41327",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFFFB04A.toInt(), fondo = 0xFF101010.toInt()),
        ),
        "super_mario_land_first_gb_model.wsz" to Entrada(
            "877d2a641e61ae50830faacb493c76d80dc1a85ba2658fec76aa948ab3023633",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, acento = 0xFFD8FF5A.toInt(), fondo = 0xFF0F3D1B.toInt()),
        ),
        "unreal_skin_of_the_same_game.wsz" to Entrada(
            "093da993de1e4d262984ee0b841b39ae74531434b1d32bcba442082d00c1962b",
            Ayuda(principal = Principal.CHIP_PL_ACTIVO, acento = 0xFFFF4A3A.toInt(), fondo = 0xFF140000.toInt()),
        ),
        "vgachip.wsz" to Entrada(
            "2f222fe30e80422372f5c65e3c0ca255e41d7ebb9e94e1ecd3ffe978e1d5de00",
            Ayuda(carrilLimpio = true, on = Etiqueta.ENCIMA, presets = Etiqueta.ENCIMA, grafica = true, bandas = true, tira = true, acento = 0xFFFFE14A.toInt(), fondo = 0xFF0C1A0C.toInt()),
        ),
        "windows_xp.wsz" to Entrada(
            "5e6f5af6aef49dc72d4deb5c8638765636438fa5a25aa05197fb67e2dd6ede9a",
            Ayuda(principal = Principal.SUBRAYADO, acento = 0xFFFFC24A.toInt(), fondo = 0xFF16337E.toInt()),
        ),
        "xbox2.wsz" to Entrada(
            "0391b696b7349c6a39b7731dc5f87b69f4e9e4f0b2c08c512907d40a6162b87a",
            Ayuda(on = Etiqueta.DEBAJO, guias = true, marcas = true, acento = 0xFF7CFF5A.toInt(), fondo = 0xFF0A120C.toInt()),
        ),
        "yunaofffx.wsz" to Entrada(
            "d66176adee190d9b1d1794ad29a88e3100326842a0d0a0cba5f354139e4ec6c9",
            Ayuda(principal = Principal.CHIPS, acento = 0xFF8FF0CC.toInt(), fondo = 0xFF101842.toInt()),
        ),
        "zelda_amp_3.wsz" to Entrada(
            "99c32796743be02a2c6d898ee8d375a2a8cb1b4542c3bd39893aaa6898d0460b",
            Ayuda(on = Etiqueta.DEBAJO, presets = Etiqueta.DEBAJO, principal = Principal.CHIPS, acento = 0xFFFFE08A.toInt(), fondo = 0xFF102A14.toInt()),
        ),
    )

    val archivos: Set<String> get() = entradas.keys

    fun candidato(nombre: String): Boolean = nombre.lowercase(Locale.ROOT) in entradas

    fun identificar(nombre: String, firma: String): Ayuda? =
        entradas[nombre.lowercase(Locale.ROOT)]?.takeIf { it.firma == firma.lowercase(Locale.ROOT) }?.ayuda
}

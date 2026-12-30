# Pruebas y mediciones del ecualizador (fuera de Gradle)

`correr.sh` ejecuta el `EqProcessor` REAL contra **sustitutos** de Media3 y de Context. `medir.sh [commit]` imprime las
métricas con señales sintéticas del árbol actual o de un commit (`medir.sh 7c4d10b` = antes de la protección).
Nada de esto valida ExoPlayer ni el teléfono. Las pruebas del cálculo sí están en Gradle: `CadenaEqTest`.

    KOTLINC=... STDLIB=... JUNIT=... HAMCREST=... pruebas-eq/correr.sh

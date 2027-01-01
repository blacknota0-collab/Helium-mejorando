FIX DE COMPILACION GRADLE — Chat Local

El workflow falla porque el repositorio ya no contiene app/build.gradle.kts.
El módulo :app queda sin el plugin com.android.application, por eso Gradle no
registra la tarea :app:assembleDebug.

APLICAR:
1. Descomprime este ZIP en la raíz del repositorio (mantén la carpeta app/).
2. Confirma que el archivo queda en app/build.gradle.kts.
3. Ejecuta:
   ./gradlew :app:tasks --all
   ./gradlew :app:assembleDebug --no-daemon
4. Sube app/build.gradle.kts al repositorio y vuelve a ejecutar el workflow.

Este archivo restaura la configuración Android/Kotlin/Compose del módulo app
que estaba presente anteriormente en este mismo repositorio. No cambia el
workflow ni los fuentes Kotlin. No incluye claves de firma ni secretos.

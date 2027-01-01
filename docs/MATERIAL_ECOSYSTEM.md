# Material Ecosystem update

Este paquete aplica mejoras al repositorio `blacknota0-collab/mejorando` (rama `main` observada en la revisión).

## Qué cambia

- **Estudio visual global**: abre desde Herramientas o Apariencia. Cambia tema claro/oscuro/sistema, acento (incluido color dinámico en Android 12+), escala tipográfica y densidad de chats. Guarda los ajustes mediante `AppSettings`; `ChatLocalTheme` ya se encuentra en la raíz de `MainActivity`, así que el estilo se propaga a todas las pantallas Compose.
- **Galería separada por tipo**: pestañas independientes de Fotos y Vídeos, búsqueda unificada, álbumes y biblioteca. Añade un selector de orden por fecha. La biblioteca conserva Música, Favoritos y Papelera.
- **Música**: controles de salto de 10 y 30 segundos y cola más visible; sigue usando Media3/MediaSession y el servicio de reproducción en segundo plano que ya existen.
- **Vídeo**: la pestaña nueva abre el visor Media3 local existente, y la herramienta Video Local mantiene su reproductor de catálogo independiente.

## Aplicación

1. Descomprime este ZIP.
2. Abre una terminal en la raíz del repositorio `mejorando`.
3. Ejecuta el script de la carpeta descomprimida (sustituye `/ruta/al/paquete` por su ubicación real).
4. Revisa `git diff` y compila antes de integrar.


Desde la raíz del repositorio:

```bash
python3 /ruta/al/paquete/material-ecosystem-update/apply_ecosystem_update.py
```

Ejecuta el comando desde la raíz del repositorio clonado. El script es idempotente: verifica los puntos de inserción y no vuelve a duplicar cambios ya aplicados. Está pensado para el commit base observado durante esta actualización; ante cambios locales incompatibles, aborta en vez de sobrescribirlos.

## Arquitectura y licencia

La implementación conserva el motor local de archivos, `GalleryStore`, `MediaViewerDialog`, `AudioPlaybackService`, Media3 y el tema raíz existentes. Se adoptan principios de MaterialFiles (navegación y presentación consistentes, tema coherente y separación entre backend y UI), sin copiar su código fuente. Referencia: https://github.com/blacknota0-collab/MaterialFiles (GPL-3.0).

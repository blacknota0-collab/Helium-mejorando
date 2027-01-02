# PATCH NOTES — Espacio unificado, Hub nativo y UI viva (Helium)

Fecha: 2026-01-02  
Rama sugerida: `feat/unified-space-hub-native`

## Resumen

Se avanza el rediseño del documento maestro:

- **Espacio** parametrizado (`source` + `filter`) con atajos desde Hub/Library.
- Modelo `UnifiedMediaItem` + enums `SpaceSource` / `SpaceItemType`.
- `UnifiedSpaceScreen` con segmentos Local/TeleDrive, chips de filtro, hápticos, `pressScale` y mini-reproductor.
- Navegación inferior: pestaña TOOLS → etiqueta **Hub**; LIBRARY → **Espacio**.
- `dismissOverlay` compatible con `ToolOverlay.UnifiedSpace` como data class.

## Archivos nuevos

| Ruta | Descripción |
|------|-------------|
| `app/src/main/java/com/example/data/model/UnifiedMediaItem.kt` | Enums + modelo unificado |
| `app/src/main/java/com/example/ui/viewmodel/ChatLocalViewModelSpaceExt.kt` | `openUnifiedSpace(source, filter)` + atajos fotos/música/video/TeleDrive/archivos/docs |

## Archivos modificados

| Ruta | Cambio |
|------|--------|
| `app/src/main/java/com/example/ui/viewmodel/ChatUiState.kt` | `ToolOverlay.UnifiedSpace` pasa a data class con defaults |
| `app/src/main/java/com/example/ui/viewmodel/CloudAiChatExt.kt` | Eliminado `openUnifiedSpace()` zero-arg (ahora en SpaceExt) |
| `app/src/main/java/com/example/ui/viewmodel/ChatLocalViewModel.kt` | `dismissOverlay` usa `is ToolOverlay.UnifiedSpace` |
| `app/src/main/java/com/example/ui/screens/ToolOverlays.kt` | Host monta `is ToolOverlay.UnifiedSpace` con source/filter |
| `app/src/main/java/com/example/ui/screens/UnifiedSpaceScreen.kt` | UI completa con segmentos, filtros y accesos |
| `app/src/main/java/com/example/ui/navigation/MainNavigationChrome.kt` | Labels Hub / Espacio |

## Ya presentes en el repo (no tocados o solo reutilizados)

- `AliveStatusOrb.kt` + `pressScale`
- `HubScreen.kt` (accesos rápidos OCR / TeleDrive / Espacio)
- Integración `MainTab.TOOLS -> HubScreen` en `ChatLocalRootApp`

## Cómo aplicar

1. Descomprimir este zip **en la raíz del repo** (sobrescribe los paths listados).
2. Sync Gradle / Invalidate caches si hace falta.
3. Compilar: `./gradlew :app:assembleDebug --no-daemon`
4. Probar en S24 Ultra: Hub → Espacio, filtros, Predictive Back, retorno a Espacio desde TeleDrive/Galería vía `openFromSpace`.

## Pendiente (siguiente iteración)

- Biblioteca con 3 segmentos reales Local / TeleDrive / Docs-Skills (hoy Library sigue centrada en documentos/skills).
- Listado real de media Local/TeleDrive dentro de Espacio (ahora son accesos a módulos existentes).
- Telemetría térmica en Hub (`ThermalGuard` + badges dinámicos adicionales).
- Helpers nativos extra (DeX drag-drop, TileService, Glance) si aún no están cableados en MainActivity.

## Commit sugerido

```
feat: unify Espacio (source/filter), Hub labels, Alive UI space shortcuts
```

## Iteración 2 — Library 3 segmentos + Home fijados

### LibraryScreen.kt
- Título **Espacio**
- 3 segmentos: **Local** / **TeleDrive** / **Docs/Skills**
- Buscador oculto en TeleDrive
- Accesos rápidos con `pressScale` + hápticos a FileManager, Fotos, Música, Video, TeleDrive, Espacio unificado
- Docs/Skills conserva listado, renombrar, carpeta y skills

### HomeScreen.kt (ContactsListScreen)
- Píldora de estado usa `AliveStatusOrb` (respira si modelo en RAM o térmico activo)
- Carrusel horizontal de chats **fijados** (oculto con búsqueda o filtro de etiqueta)

## 8.17
- Perfil: 4 bloques plegados por defecto.
- Gestor de archivos: "analizar con IA" ya no carga archivos grandes completos en RAM.

## 8.18
- TeleDrive: opción "Subir solo con Wi-Fi" (apagada por defecto).

## 8.19
- Arrastrar y soltar texto o un archivo desde otra app.
- Miniaturas de fotos y videos en el Gestor de archivos.

## 8.20
- APK más liviano: dex comprimido.

## 8.21
- ChatLocalViewModel dividido en archivos de menos de 300 lineas, sin cambios de funcionamiento.

## 8.22
- Segunda tanda: 23 archivos grandes divididos, sin cambios de funcionamiento.

## 8.23
- Tercera tanda: 9 archivos grandes divididos, sin cambios de funcionamiento.

## 8.24
- Gestor de archivos: la pantalla se dividio en archivos de menos de 300 lineas.

# God's Eye — Auditoría técnica (Fase 1)

Fecha de inspección: 2027-01-01 · Rama: `main` · HEAD local: `8c489d1` (no subido: falta acceso de push).

Alcance: código real en `app/src/main`, `app/tools` y `app/src/test`. No se ejecutó compilación ni pruebas de esta fase porque la sandbox no tiene Gradle ni SDK de Android; la validación depende de CI.

## 1. Inventario de componentes

| Archivo | Líneas | Responsabilidad actual | Estado |
|---|---|---|---|
| `godseye/GodsEyeDataEngine.kt` | 775 | Descarga y normaliza 7 feeds; caché en memoria y disco | Funcional, monolítico |
| `godseye/GodsEyeModels.kt` | 685 | Enum de capas, entidades, estado, regiones (GeoCatalog) | Funcional; enum cerrado |
| `godseye/Sgp4Propagator.kt` | 472 | Propagación SGP4/TEME→geodésica, ground track | Implementado, con pruebas |
| `godseye/GodsEyeSpatialBuilders.kt` | 598 | Construye escenas/entidades para el globo | Parcial |
| `godseye/TacticalSequenceBuilder.kt` | 318 | Secuencias tácticas (ruta, cámara) | Ilustrativo |
| `app/tools/generate_tactical_glb.py` | 529 | Genera GLB procedurales | Ilustrativo (no fotogramétrico) |
| `godseye/GodsEyeStage16x9.kt` | 1077 | WebView Cesium, paso de datos a JS, shaders | Funcional; archivo grande |
| `assets/globe/index.html` | ~2600+ | Globo CesiumJS, capas de imagen, terreno, edificios | Funcional |
| `assets/globe/spatial_modes.js` | 815 | Ruta, trayectorias, fotos, marcadores | Funcional |
| `godseye/GodsEyeCameraPipeline.kt` | 182 | Cámara/pipeline | Revisar |
| `shodan/ShodanEngine.kt` | 375 | Shodan | **Silenciado** (`FeatureToggles.SHODAN_MODULE_ENABLED = false`) |
| `shodan/InternetDbClient.kt` | 99 | InternetDB sin clave, IP libre | Funcional |
| `system/WeatherEngine.kt` | — | Open-Meteo (pronóstico puntual + geocodificación) | Existe, **no integrado** en God's Eye |
| `ui/CapitainViewModel.kt` | ~4000 | Estado global, capas, Cesium, chat, ajustes | Sobrecargado (193 KB) |
| `ui/theater/FullscreenGodsEyeOverlay.kt`, `GodsEyeModeOverlays.kt`, `SpatialModeHudOverlays.kt` | — | HUD de vuelo, overlays | Funcional |
| `AndroidManifest.xml` | — | Permisos y servicios | Ver sección 7 |

## 2. Qué funciona y con qué datos

Fuentes consultadas realmente por `GodsEyeDataEngine.fetchSingleLayer` (sin clave salvo indicación):

| Capa (`GodsEyeLayer`) | Fuente | Endpoint | Tipo de dato | Observaciones |
|---|---|---|---|---|
| QUAKES · Sismos | USGS | `earthquake.usgs.gov/.../all_day.geojson` | Observaciones reales (24 h) | Bien base |
| FLIGHTS · Vuelos | adsb.lol, OpenSky | `api.adsb.lol/v2/lat/.../dist/...`, `opensky-network.org/api/states/all` | Observaciones reales | Radio por región; OpenSky anónimo tiene cuota limitada |
| SATELLITES · Órbita | CelesTrak GP | `gp.php?GROUP=stations&FORMAT=json` | Elementos orbitales + SGP4 calculado | Solo el grupo *stations* (~unos pocos objetos); no los 128 de la referencia visual |
| FIRES · Incendios | NASA FIRMS | `.../MODIS_C6_1_Global_24h.csv` | Detecciones satelitales, ventana 24 h | MODIS 24 h no es observación instantánea; no confirma incendio en tierra |
| HAZARDS · Amenazas | NASA EONET | `eonet.gsfc.nasa.gov/api/v3/events?status=open&limit=30` | Eventos naturales abiertos | Bien base |
| LAUNCHES · Lanzamientos | Launch Library 2 | `ll.thespacedevs.com/2.2.0/launch/upcoming/?limit=8` | Próximos lanzamientos | Bien base |
| SHODAN · Exposición | Shodan | — | — | Silenciado; InternetDB sí está activa como herramienta de chat |

Base geográfica (`assets/globe/index.html`):

- Capa 0: Natural Earth II local (offline, `maximumLevel: 2`).
- Capa 1: Esri World Imagery por `server.arcgisonline.com` sin clave. **Revisar términos de uso antes de distribuir.**
- Con token de Cesium ion del usuario: World Imagery (Ion), World Terrain y OSM Buildings. Sin token, el globo cae a elipsoide y no hay terreno ni edificios; esto se informa en el estado.

Datos que **no** son reales en la interfaz actual: ninguno de los elementos numéricos de la captura de referencia (128 satélites, 24 vuelos, 18 buques, 47 incendios, "Datos actualizados hace 2 min") está conectado a las fuentes descritas. Son ilustrativos.

## 3. Datos ilustrativos o de referencia

- Modelos GLB de `assets/globe/models/` (avión, barco, satélite, baliza): representaciones visuales.
- `TacticalSequenceBuilder` y `generate_tactical_glb.py`: geometría procedural.
- `GodsEyeSpatialBuilders`: escenas de demostración con fotos y rutas; debe separarse de datos reales.
- `GodsEyeModels.kt:212`: enlace `app.godseyeview.ai` para compartir; no es una fuente de datos.

## 4. Conexiones externas operativas (según código)

Operativas en código: USGS, adsb.lol, OpenSky, CelesTrak, NASA FIRMS, NASA EONET, Launch Library 2, Esri, Open-Meteo (WeatherEngine, fuera de God's Eye), InternetDB, api.ipify.org (IP pública).

No existen en el código: AIS (AISStream/AISHub), NOAA/NHC/EUMETSAT, METAR ni rayos. **No hay ninguna integración de tráfico marítimo ni de meteorología de satélite en God's Eye.**

No verificado en ejecución: ninguna de estas conexiones se ha probado contra el servicio real desde esta sandbox.

## 5. Dependencias innecesarias y acoplamientos

- `CapitainViewModel.kt` (≈193 KB, ≈200 referencias a God's Eye) mezcla estado de chat, ajustes, capas y sensores. Es el principal obstáculo para un gestor de capas independiente.
- `GodsEyeDataEngine` tiene las siete fuentes en un solo archivo, con la lógica de caché, HTTP y normalización mezclada.
- `GodsEyeLayer` es un enum cerrado: añadir una capa exige modificar el núcleo. El gestor de capas debe aceptar módulos registrados.
- El estado de capa (`LayerStatus`) solo tiene `ok`, `fromCache`, `count` y `note`. No distingue *Disponible / Cargando / Actualizado / Desactualizado / Sin conexión / Error de proveedor / Sin datos para la región*, que pide la especificación.
- Las capas de God's Eye y la de `WeatherEngine` no comparten modelo de datos.

## 6. Problemas que impedirían ampliar el sistema

1. **Marca de actualización engañosa.** `refreshGodsEyeLayers` fija `lastUpdatedMs = now` aunque todas las capas hayan fallado. La HUD diría "Datos actualizados" sin datos nuevos. Corrección prevista en Fase 3.
2. **Caché por región solo en vuelos, incendios y Shodan.** Sismos, órbita, amenazas y lanzamientos usan clave global; si cambia la región, el resultado puede no corresponder. Revisar en Fase 3.
3. **Sin antigüedad visible de elementos orbitales.** `epochIso` se guarda, pero no se muestra la edad del TLE/GP ni se marca la posición como calculada. La especificación exige indicarlo.
4. **Sin control de concurrencia por capa.** Todas las capas se piden juntas; un proveedor lento retrasa el conjunto aunque el `timeout` de 8 s limita el daño.
5. **Fuente FIRMS de 24 h.** Se presenta como "Incendios activos" sin hora de observación por detección (el CSV sí la trae; verificar que se muestre).
6. **Esri sin clave y sin atribución clara en HUD.** Revisar términos antes de producción.
7. **Errores silenciosos en Cesium.** Si el token es inválido, la UI cae a elipsoide y el estado se comunica por `onTerrainStatus`; se debe verificar que la HUD lo muestre siempre.

## 7. Seguridad y permisos (`AndroidManifest.xml`)

Permisos declarados que **no son necesarios para God's Eye** y que deben revisarse en otra tarea (no se eliminan aquí sin justificación por dependencias de otras funciones): `RECORD_AUDIO`, `READ_CALENDAR`, `READ_CONTACTS`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, `SCHEDULE_EXACT_ALARM`, `com.android.alarm.permission.SET_ALARM`.

Ubicación: `ACCESS_FINE_LOCATION` y `ACCESS_COARSE_LOCATION` son necesarios para el origen del usuario; ya se pide con el flujo existente.

No se debilitó `AppAccessPolicy` ni las validaciones de aplicación en primer plano. Este trabajo no toca esa capa.

## 8. Pruebas existentes relevantes

- `Sgp4PropagatorTest.kt`, `GlobeAndSpatialTest.kt` (18 pruebas), `GodsEyeSpatialBuildersTest.kt`, `GodsEyeAndRouterTest.kt`, `TacticalSequenceBuilderTest.kt`, `InternetDbClientTest.kt`.
- No existen pruebas de: normalización por fuente, caché con expiración, estado por capa, selección de entidades, conversión de coordenadas de la HUD ni funcionamiento sin conexión.

## 9. Funcionalidades reutilizables

- `Sgp4Propagator` con pruebas: base para la capa espacial.
- `SpatialDiskCache`: caché en disco ya existente.
- Normalizadores de cada feed en `GodsEyeDataEngine`: se pueden mover a módulos sin reescribirlos.
- `WeatherEngine` (Open-Meteo): punto de partida para meteorología puntual.
- `spatial_modes.js` y el puente `CapitainGlobeBridge`: ya sincronizan entidades y estado con el globo.
- Pipeline de Cesium ion con token: ya está implementado.

## 10. Acciones previstas (no ejecutadas en esta fase)

| Fase | Acción concreta | Criterio de cierre |
|---|---|---|
| 2 · Base | Separar capa base en módulo; documentar atribución Esri; confirmar estado sin token | Pruebas de configuración; verificación visual en dispositivo |
| 3 · Gestor | `LayerModule` con estado (disponible, cargando, actualizado, desactualizado, sin conexión, error de proveedor, sin datos), caché y TTL por módulo, modelo normalizado con procedencia y fechas | Pruebas de caché, expiración y estado; `lastUpdatedMs` solo cuando hay datos nuevos |
| 4 · Fuentes | Añadir AISStream (requiere clave; sin clave, la capa queda "sin conexión"), NOAA/NHC (huracanes activos), y reutilizar `WeatherEngine` como meteorología puntual; mostrar edad de TLE | Cada fuente probada contra su endpoint real; sin datos inventados |
| 5 · Interfaz | Panel de capas con conmutadores reales, panel contextual, HUD, cronología solo si hay histórico | Verificación visual |
| 6 · Inteligencia | Correlación y resúmenes solo sobre datos de las capas | Cada hipótesis marcada como tal |
| 7 · Optimización | Agrupación de marcadores, límites de entidades, calidad adaptable | Medición en dispositivo de 3 GB |
| 8 · Verificación | CI, pruebas nuevas, verificación visual | Evidencia por fase |

## 11. Bloqueos actuales

- **Push bloqueado.** El commit `8c489d1` (proveedores de modelo) y este documento no pueden subirse: la sandbox no tiene credenciales de Git para `github.com/whiteh-hash/C.a.p.i.t.a.i.n-proyect`.
- **Sin compilación local.** La validación solo puede hacerse por CI una vez subido el código.
- **Sin credenciales de proveedores** para AISStream, Cesium ion y Shodan (esta última silenciada).

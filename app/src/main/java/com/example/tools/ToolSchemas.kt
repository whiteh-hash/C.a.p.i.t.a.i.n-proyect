package com.example.tools

import org.json.JSONArray
import org.json.JSONObject

object ToolSchemas {
    /**
     * Derives the tool names advertised in the system prompt directly from the schemas
     * actually sent to OpenRouter, so the two can never drift apart or fall out of order.
     */
    fun getActiveToolNames(
        consentedCategories: Set<String>,
        shizukuConnected: Boolean,
        shodanEnabled: Boolean = false
    ): List<String> {
        val array = buildOpenRouterToolsSchema(consentedCategories, shizukuConnected, shodanEnabled)
        return (0 until array.length()).map {
            array.getJSONObject(it).getJSONObject("function").getString("name")
        }
    }

    /** Full catalog of names (all consents granted, Shizuku and Shodan enabled). Useful for contract tests. */
    fun allToolNames(): List<String> = getActiveToolNames(
        consentedCategories = ConsentCategory.entries.map { it.id }.toSet(),
        shizukuConnected = true,
        shodanEnabled = true
    )

    fun buildOpenRouterToolsSchema(
        consentedCategories: Set<String>,
        shizukuConnected: Boolean,
        shodanEnabled: Boolean = false
    ): JSONArray {
        val array = JSONArray()
        array.put(
            toolSchema(
                name = "web_search",
                description = "Busca información actual en la web sin API keys usando respaldo multi-fuente.",
                properties = JSONObject()
                    .put("query", propString("Consulta de búsqueda"))
                    .put("max_results", propInt("Cantidad máxima entre 1 y 8")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "web_extract",
                description = "Extrae y limpia el texto legible de una URL HTTPS pública.",
                properties = JSONObject().put("url", propString("URL HTTPS completa")),
                required = listOf("url")
            )
        )
        array.put(
            toolSchema(
                name = "open_in_app_window",
                description = "Abre CUALQUIER aplicación o servicio (YouTube, YouTube Music, Spotify, SoundCloud, Deezer, TikTok, Instagram, Wikipedia, Google, GitHub, Maps, Reddit, Twitch, Netflix, WhatsApp Web, etc.) en una mini-ventana flotante estilo PC dentro de C.A.P.I.T.A.I.N. sin salir de la app, y cancela automáticamente cualquier voz/TTS para no cortar la reproducción.",
                properties = JSONObject()
                    .put("url_or_query", propString("URL HTTPS, ID de YouTube, nombre de app o búsqueda/canción"))
                    .put("title", propString("Título corto de la ventana"))
                    .put("kind", propString("youtube, youtube_music, spotify, soundcloud, deezer, tiktok, instagram, facebook, x, reddit, twitch, netflix, wikipedia, google, github, maps, app o web"))
                    .put("autoplay", propBool("true si el usuario pide reproducir música, video o audio")),
                required = listOf("url_or_query")
            )
        )
        array.put(
            toolSchema(
                name = "launch_app",
                description = "Abre una aplicación instalada en el dispositivo por su nombre de paquete exacto (sin requerir Shizuku cuando tiene lanzador estándar).",
                properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                required = listOf("package")
            )
        )
        array.put(
            toolSchema(
                name = "remember_fact",
                description = "Guarda una preferencia, nombre, trato o dato importante del usuario en memoria persistente local.",
                properties = JSONObject()
                    .put("key", propString("Clave corta en minúsculas, ej. trato, ciudad, preferencia"))
                    .put("value", propString("Valor exacto a recordar")),
                required = listOf("key", "value")
            )
        )
        array.put(
            toolSchema(
                name = "forget_fact",
                description = "Elimina un dato previamente guardado en memoria persistente local (requiere confirmación).",
                properties = JSONObject().put("key", propString("Clave exacta a olvidar")),
                required = listOf("key")
            )
        )
        array.put(
            toolSchema(
                name = "get_weather",
                description = "Obtiene el clima real actual mediante Open-Meteo (ubicación del dispositivo o ciudad).",
                properties = JSONObject().put("city", propString("Ciudad opcional, vacío para ubicación local")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "set_flashlight",
                description = "Enciende o apaga la linterna trasera del dispositivo.",
                properties = JSONObject().put("enabled", propBool("true para encender, false para apagar")),
                required = listOf("enabled")
            )
        )
        array.put(
            toolSchema(
                name = "set_alarm",
                description = "Crea una alarma en el reloj del sistema.",
                properties = JSONObject()
                    .put("hour", propInt("Hora 0 a 23"))
                    .put("minute", propInt("Minuto 0 a 59"))
                    .put("label", propString("Etiqueta opcional")),
                required = listOf("hour", "minute")
            )
        )
        array.put(
            toolSchema(
                name = "start_timer",
                description = "Inicia un temporizador en el reloj del sistema.",
                properties = JSONObject()
                    .put("seconds", propInt("Duración en segundos"))
                    .put("label", propString("Etiqueta opcional")),
                required = listOf("seconds")
            )
        )
        array.put(
            toolSchema(
                name = "add_task",
                description = "Agrega una tarea o recordatorio local con notificación programada opcional.",
                properties = JSONObject()
                    .put("title", propString("Título de la tarea"))
                    .put("in_minutes", propInt("Minutos para el recordatorio (0 sin alarma)")),
                required = listOf("title")
            )
        )
        array.put(
            toolSchema(
                name = "list_tasks",
                description = "Lista las tareas y recordatorios locales pendientes.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "add_note",
                description = "Guarda una nota rápida dictada o escrita en Room.",
                properties = JSONObject()
                    .put("title", propString("Título corto"))
                    .put("content", propString("Contenido completo"))
                    .put("tag", propString("Etiqueta opcional")),
                required = listOf("content")
            )
        )
        array.put(
            toolSchema(
                name = "search_memory",
                description = "Busca en el historial de conversaciones, hechos guardados y notas locales.",
                properties = JSONObject().put("query", propString("Término de búsqueda")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "get_calendar_events",
                description = "Lee los próximos eventos del calendario local si tiene permiso.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "search_contacts",
                description = "Busca contactos por nombre si el permiso READ_CONTACTS está concedido.",
                properties = JSONObject().put("query", propString("Nombre o parte del nombre")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "open_dialer",
                description = "Abre el marcador telefónico con el número indicado sin llamar automáticamente (requiere confirmación).",
                properties = JSONObject().put("phone", propString("Número telefónico")),
                required = listOf("phone")
            )
        )
        array.put(
            toolSchema(
                name = "open_sms",
                description = "Abre un borrador de SMS listo para enviar manualmente (requiere confirmación).",
                properties = JSONObject()
                    .put("phone", propString("Número telefónico"))
                    .put("message", propString("Texto del mensaje")),
                required = listOf("phone", "message")
            )
        )
        array.put(
            toolSchema(
                name = "send_message",
                description = "Prepara/envía un mensaje por SMS (compositor) o respuesta a notificación (requiere confirmación).",
                properties = JSONObject()
                    .put("phone", propString("Número telefónico si es SMS"))
                    .put("notification_key", propString("Clave de notificación RemoteInput si respondes una notificación"))
                    .put("message", propString("Texto del mensaje")),
                required = listOf("message")
            )
        )
        array.put(
            toolSchema(
                name = "place_call",
                description = "Prepara una llamada abriendo el marcador del sistema (sin CALL_PHONE; requiere confirmación).",
                properties = JSONObject().put("phone", propString("Número telefónico")),
                required = listOf("phone")
            )
        )
        array.put(
            toolSchema(
                name = "media_control",
                description = "Controla la reproducción multimedia activa del teléfono.",
                properties = JSONObject().put("action", propString("play_pause, next, previous o stop")),
                required = listOf("action")
            )
        )
        array.put(
            toolSchema(
                name = "read_recent_notifications",
                description = "Lee las últimas notificaciones no sensibles capturadas por el listener local.",
                properties = JSONObject().put("limit", propInt("Cantidad entre 1 y 15")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "reply_notification",
                description = "Responde una notificación activa con soporte RemoteInput (requiere confirmación).",
                properties = JSONObject()
                    .put("key", propString("Clave exacta de notificación devuelta por read_recent_notifications"))
                    .put("message", propString("Texto de respuesta")),
                required = listOf("key", "message")
            )
        )
        array.put(
            toolSchema(
                name = "read_clipboard",
                description = "Lee el texto actual del portapapeles bajo solicitud explícita.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "write_clipboard",
                description = "Copia texto al portapapeles del dispositivo.",
                properties = JSONObject().put("text", propString("Texto a copiar")),
                required = listOf("text")
            )
        )
        array.put(
            toolSchema(
                name = "device_status",
                description = "Consulta estado local del dispositivo, batería, RAM, red, brillo, volumen, voz española y enlace Shizuku.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "environment_report",
                description = "Genera un reporte completo e instantáneo del entorno (hardware, RAM, almacenamiento, batería, red, motor de voz español/Kokoro, Ubuntu 24.04, /mnt/storage, Shizuku, pool gratuito de OpenRouter y últimas herramientas).",
                properties = JSONObject()
                    .put("force_refresh", propBool("true para ignorar la caché breve de 4s")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "set_volume",
                description = "Ajusta el volumen de un canal de audio de 0 a 100 por ciento (requiere confirmación cuando lo inicia el modelo).",
                properties = JSONObject()
                    .put("stream", propInt("3=música, 2=timbre, 4=alarma, 5=notificaciones"))
                    .put("percent", propInt("Nivel entre 0 y 100")),
                required = listOf("percent")
            )
        )
        array.put(
            toolSchema(
                name = "list_installed_apps",
                description = "Busca y lista aplicaciones instaladas con su nombre visible y nombre de paquete exacto.",
                properties = JSONObject()
                    .put("query", propString("Filtro opcional por nombre o paquete")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "shell_exec",
                description = "Ejecuta un comando seguro en la consola integrada o consulta Shizuku (requiere confirmación).",
                properties = JSONObject().put("command", propString("Comando a ejecutar sin encadenamientos ni redirecciones")),
                required = listOf("command")
            )
        )
        array.put(
            toolSchema(
                name = "execute_command",
                description = "Ejecuta un comando en el sandbox local o vía Shizuku de solo lectura (requiere confirmación).",
                properties = JSONObject().put("command", propString("Comando a ejecutar")),
                required = listOf("command")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_list",
                description = "Lista los archivos y carpetas dentro del espacio de trabajo persistente de C.A.P.I.T.A.I.N.",
                properties = JSONObject().put("path", propString("Subcarpeta opcional dentro del workspace")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "workspace_read",
                description = "Lee el contenido de un archivo de texto, script, JSON o CSV dentro del workspace.",
                properties = JSONObject().put("path", propString("Ruta relativa dentro del workspace")),
                required = listOf("path")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_write",
                description = "Crea, sobrescribe o anexa un archivo, script, nota técnica o reporte dentro del workspace persistente.",
                properties = JSONObject()
                    .put("path", propString("Ruta relativa, ej. reportes/analisis.txt o scripts/nota.sh"))
                    .put("content", propString("Contenido completo"))
                    .put("append", propBool("true para anexar al final, false para sobrescribir")),
                required = listOf("path", "content")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_search",
                description = "Busca texto dentro de los archivos del workspace local.",
                properties = JSONObject()
                    .put("query", propString("Texto a buscar"))
                    .put("path", propString("Subcarpeta o archivo opcional")),
                required = listOf("query")
            )
        )
        array.put(
            toolSchema(
                name = "workspace_delete",
                description = "Elimina un archivo o subcarpeta específica dentro del workspace local (requiere confirmación).",
                properties = JSONObject().put("path", propString("Ruta relativa a eliminar")),
                required = listOf("path")
            )
        )
        array.put(
            toolSchema(
                name = "delete_item",
                description = "Elimina un elemento local: archivo del workspace, dato de memoria, tarea o nota (requiere confirmación).",
                properties = JSONObject()
                    .put("kind", propString("workspace, fact, task o note"))
                    .put("id_or_key", propString("Ruta relativa, clave de memoria o ID numérico")),
                required = listOf("kind", "id_or_key")
            )
        )
        array.put(
            toolSchema(
                name = "ubuntu_status",
                description = "Verifica el kernel Linux real, arquitectura ARM64, estado de Termux y opcionalmente genera el script de instalación de Ubuntu PRoot.",
                properties = JSONObject().put("generate_script", propBool("true para generar scripts/setup_ubuntu_termux.sh")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "list_playbooks",
                description = "Lista los playbooks (automatizaciones multi-paso) guardados en workspace/playbooks.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "save_playbook",
                description = "Crea y guarda una automatización reutilizable multi-paso en workspace/playbooks.",
                properties = JSONObject()
                    .put("id", propString("Identificador corto en minúsculas con guiones bajos"))
                    .put("name", propString("Nombre visible del playbook"))
                    .put("description", propString("Qué hace el playbook"))
                    .put("steps_json", propString("Array JSON de pasos: [{\"kind\":\"shell|tool\",\"command\":\"...\",\"args_json\":\"{}\"}]")),
                required = listOf("id", "name", "steps_json")
            )
        )
        array.put(
            toolSchema(
                name = "obtener_vuelos_cercanos",
                description = "Consulta vuelos ADS-B reales (adsb.lol / OpenSky) cerca de coordenadas o del GPS autorizado.",
                properties = JSONObject()
                    .put("lat", propString("Latitud opcional (-89 a 89)"))
                    .put("lon", propString("Longitud opcional (-180 a 180)"))
                    .put("radius_km", propInt("Radio en km entre 20 y 500")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "obtener_satelites",
                description = "Consulta estaciones orbitales y satélites reales del catálogo CelesTrak (GP/TLE).",
                properties = JSONObject()
                    .put("limit", propInt("Cantidad máxima entre 1 y 30")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "obtener_sismos",
                description = "Consulta sismos y terremotos reales de las últimas 24h (USGS) filtrables por ubicación, radio y magnitud mínima.",
                properties = JSONObject()
                    .put("lat", propString("Latitud opcional"))
                    .put("lon", propString("Longitud opcional"))
                    .put("radius_km", propInt("Radio en km entre 50 y 20000"))
                    .put("min_mag", propString("Magnitud mínima (ej. 2.5 o 4.0)")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "obtener_incendios",
                description = "Consulta incendios activos y anomalías térmicas reales de las últimas 24h (NASA FIRMS MODIS C6.1).",
                properties = JSONObject()
                    .put("lat", propString("Latitud opcional"))
                    .put("lon", propString("Longitud opcional"))
                    .put("radius_km", propInt("Radio en km entre 50 y 5000")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "leer_sensores_dispositivo",
                description = "Lee sensores nativos del dispositivo Android (GPS si tiene permiso, brújula, acelerómetro y giroscopio).",
                properties = JSONObject()
                    .put("force_gps", propBool("true para solicitar una fijación GPS fresca")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "enfocar_camara_globo",
                description = "Hace volar suavemente la cámara del globo 3D CesiumJS a una región o coordenadas (hasta 500 m de altitud).",
                properties = JSONObject()
                    .put("region", propString("Nombre de país o ciudad opcional"))
                    .put("lat", propString("Latitud (-85 a 85)"))
                    .put("lon", propString("Longitud (-180 a 180)"))
                    .put("zoom_level", propString("global, wide, context o detail"))
                    .put("alt_meters", propInt("Altitud exacta en metros opcional (500 a 18000000)"))
                    .put("style", propString("normal, flir, nvg, crt o noir")),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "set_map_layers",
                description = "Activa, añade o reemplaza capas de datos reales del globo 3D God's Eye sin pedir permiso.",
                properties = JSONObject()
                    .put("layers", propString("Lista separada por comas: quakes, flights, satellites, fires, hazards, launches, shodan o none"))
                    .put("replace", propBool("true para reemplazar capas activas, false para sumar"))
                    .put("refresh", propBool("true para refrescar datos reales en vivo")),
                required = listOf("layers")
            )
        )
        array.put(
            toolSchema(
                name = "select_country",
                description = "Enfoca y fija (opcionalmente) un país o región en el globo 3D God's Eye.",
                properties = JSONObject()
                    .put("region", propString("Nombre o código ISO del país/ciudad (ej. México, Japón, US, Madrid); alias aceptado: ${ToolContracts.COUNTRY_REGION_ALIAS}"))
                    .put("lock_region", propBool("true para bloquear el enfoque regional"))
                    .put("zoom_level", propString("global, wide, context o detail")),
                required = listOf("region")
            )
        )
        array.put(
            toolSchema(
                name = "control_globe_camera",
                description = "Controla la cámara del globo 3D: volar a región, órbita país, tráfico aéreo, modo cabina (cockpit), seguir ISS/satélite, zoom, estilo visual o reiniciar vista global.",
                properties = JSONObject()
                    .put("mode", propString(ToolContracts.globeCameraModesDescription))
                    .put("target", propString("Región, ciudad o nombre del estilo si aplica; alias aceptado: ${ToolContracts.GLOBE_TARGET_ALIAS}"))
                    .put("zoom_level", propString("global, wide, context o detail"))
                    .put("style", propString("normal, flir, nvg, crt o noir; alias aceptado: ${ToolContracts.GLOBE_STYLE_ALIAS}"))
                    .put("alt_meters", propInt("Altitud opcional en metros (500 a 18000000)")),
                required = listOf("mode")
            )
        )
        array.put(
            toolSchema(
                name = "configure_report_order",
                description = "Define y muestra el informe visual/dossier. Usa el slideshow editorial con imágenes para noticias/actualidad y reserva auto_open_globe=true EXCLUSIVAMENTE para informes geográficos, mapas, radar, sismos, vuelos o satélites.",
                properties = JSONObject()
                    .put("title", propString("Título del informe redactado por el modelo"))
                    .put("subtitle", propString("Subtítulo factual breve"))
                    .put("summary", propString("Resumen ejecutivo redactado por el modelo"))
                    .put("section_order", propString("Orden de secciones separado por comas (ej. resumen, sismos, vuelos, clima, noticias, sistema)"))
                    .put("panels_json", propString("Array JSON opcional de paneles: [{\"title\":\"...\",\"body\":\"...\",\"source\":\"...\",\"image_url\":\"...\",\"published_at\":\"...\"}]"))
                    .put("auto_open_globe", propBool("true ÚNICAMENTE para informes geográficos o espaciales; false para noticias o actualidad")),
                required = listOf("title", "summary")
            )
        )
        array.put(
            toolSchema(
                name = "set_mood",
                description = "Cambia explícitamente el estado de ánimo y prosodia de C.A.P.I.T.A.I.N. cuando el contexto lo amerite.",
                properties = JSONObject()
                    .put("mood", propString(ToolContracts.setMoodSchemaDescription))
                    .put("reason", propString("Motivo breve del cambio de ánimo")),
                required = listOf("mood")
            )
        )
        array.put(
            toolSchema(
                name = "close_overlays",
                description = "Cierra ventanas flotantes, informe visual, terminal, globo o todo.",
                properties = JSONObject()
                    .put("scope", propString("all, report, window, terminal o globe")),
                required = listOf("scope")
            )
        )
        array.put(
            toolSchema(
                name = "manage_focus_timer",
                description = "Inicia, pausa, reanuda o detiene el temporizador de enfoque/Pomodoro interno.",
                properties = JSONObject()
                    .put("action", propString("start, pause, resume o stop"))
                    .put("minutes", propInt("Minutos entre 1 y 120 si action=start")),
                required = listOf("action")
            )
        )
        array.put(
            toolSchema(
                name = "manage_window",
                description = "Controla la mini-ventana flotante interna (minimizar, restaurar, maximizar o cerrar).",
                properties = JSONObject()
                    .put("action", propString("minimize, restore, maximize o close"))
                    .put("target", propString("Etiqueta opcional")),
                required = listOf("action")
            )
        )
        array.put(
            toolSchema(
                name = "open_terminal",
                description = "Abre la terminal/consola integrada de C.A.P.I.T.A.I.N.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        array.put(
            toolSchema(
                name = "run_playbook",
                description = "Ejecuta un playbook guardado en el workspace (sus pasos con riesgo siguen pidiendo confirmación).",
                properties = JSONObject().put("id_or_name", propString("ID o nombre del playbook")),
                required = listOf("id_or_name")
            )
        )
        array.put(
            toolSchema(
                name = "get_morning_brief_data",
                description = "Recopila datos reales de clima, calendario, tareas pendientes, notificaciones y batería para que el modelo redacte el briefing matutino.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        // InternetDB is free and keyless: read-only lookup of ONE public IPv4 per entry (max 10).
        array.put(
            toolSchema(
                name = "internetdb_lookup",
                description = "Consulta gratuita y sin clave (Shodan InternetDB) para IPs públicas IPv4 propias o autorizadas: devuelve puertos abiertos, CPE (software y versión), hostnames, etiquetas y CVE conocidos. Solo lectura, sin escaneos ni banners; los datos se actualizan cada semana. Acepta una lista de IPs (máx. 10) o use_device_public_ip=true para revisar la IP pública de este dispositivo. Responde con los datos crudos: redacta tú la respuesta según lo que pidió el usuario.",
                properties = JSONObject()
                    .put("ips", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")).put("description", "Lista de IPv4 públicas, máximo 10"))
                    .put("use_device_public_ip", JSONObject().put("type", "boolean").put("description", "true para consultar la IP pública actual de este dispositivo")),
                required = emptyList()
            )
        )
        if (FeatureToggles.SHODAN_MODULE_ENABLED && shodanEnabled && ConsentCategory.THREAT_INTEL.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "shodan_search",
                    description = "Consulta de solo lectura al índice público de Shodan para auditoría defensiva de exposición (dispositivos, puertos, servicios públicos y cámaras públicas). No realiza escaneos ni busca credenciales; los banners se redactan automáticamente. Los filtros (ej. 'port:', 'geo:') y page>1 consumen 1 crédito de consulta; sin filtros en la página 1 no consumen créditos. Para solo contar sin gastar créditos usa shodan_count.",
                    properties = JSONObject()
                        .put(
                            "query",
                            propString(
                                "Filtro Shodan, ej. 'port:443 country:DO', 'apache' o 'has_screenshot:true' para cámaras públicas"
                            )
                        )
                        .put("limit", propInt("Cantidad máxima entre 1 y 25"))
                        .put("page", propInt("Página de resultados entre 1 y 20")),
                    required = listOf("query")
                )
            )
            array.put(
                toolSchema(
                    name = "shodan_host",
                    description = "Consulta metadatos públicos de exposición de una IP o host en Shodan (sin vulnerabilidades ni banners sin redactar).",
                    properties = JSONObject().put("ip", propString("Dirección IP o hostname válido")),
                    required = listOf("ip")
                )
            )
            array.put(
                toolSchema(
                    name = "shodan_count",
                    description = "Cuenta cuántos registros públicos coinciden con un filtro Shodan sin descargar resultados ni consumir créditos de consulta (/shodan/host/count es gratuito).",
                    properties = JSONObject().put("query", propString("Filtro Shodan")),
                    required = listOf("query")
                )
            )
            array.put(
                toolSchema(
                    name = "shodan_dns",
                    description = "Resuelve inversiones DNS públicas de una IP mediante Shodan.",
                    properties = JSONObject().put("ip", propString("Dirección IP pública")),
                    required = listOf("ip")
                )
            )
            array.put(
                toolSchema(
                    name = "shodan_api_info",
                    description = "Consulta el plan y los créditos de consulta disponibles de la clave Shodan configurada.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
        }
        // App layer (accessibility): only advertised with explicit APP_ACCESS consent.
        // There is deliberately NO tool to change app profiles: the model cannot grant itself access.
        if (ConsentCategory.APP_ACCESS.id in consentedCategories) {
            val pkgProp = propString("Nombre de paquete Android, ej. com.android.chrome. Debe tener perfil Ver o Controlar en Apps del Capitán.")
            array.put(toolSchema("app_list", "Lista las apps instaladas con su perfil de acceso (Ninguno, Ver o Controlar) y si están excluidas por seguridad. Solo lectura.", JSONObject(), emptyList()))
            array.put(toolSchema("app_get_grant", "Devuelve el perfil de acceso de una app. Solo lectura: el perfil solo lo cambia el usuario en Ajustes.", JSONObject().put("package", pkgProp), listOf("package")))
            array.put(toolSchema("app_open", "Abre una app con perfil Ver o Controlar y espera a que esté en primer plano.", JSONObject().put("package", pkgProp), listOf("package")))
            array.put(toolSchema("app_read_screen", "Lee la pantalla de una app en primer plano con perfil Ver o Controlar. Los campos de contraseña vienen protegidos.", JSONObject().put("package", pkgProp), listOf("package")))
            array.put(toolSchema(
                "app_click",
                "Pulsa el elemento cuyo texto o descripción contiene 'label' dentro de una app con perfil Controlar. Las acciones sensibles (enviar, pagar, borrar...) piden confirmación.",
                JSONObject().put("package", pkgProp).put("label", propString("Texto visible o descripción del elemento a pulsar")),
                listOf("package", "label")
            ))
            array.put(toolSchema(
                "app_type",
                "Escribe texto en el primer campo editable (nunca en contraseñas) de una app con perfil Controlar. Siempre pide confirmación.",
                JSONObject().put("package", pkgProp).put("text", propString("Texto a escribir, máximo 500 caracteres")),
                listOf("package", "text")
            ))
            array.put(toolSchema(
                "app_scroll",
                "Desplaza la pantalla de una app con perfil Controlar.",
                JSONObject().put("package", pkgProp).put("direction", propString("forward (abajo) o backward (arriba)")),
                listOf("package")
            ))
            array.put(toolSchema("app_back", "Pulsa atrás en una app con perfil Controlar.", JSONObject().put("package", pkgProp), listOf("package")))
        }
        // Privileged tools require an active Shizuku link in addition to explicit consent.
        if (!shizukuConnected) return array
        if (ConsentCategory.SYSTEM_SETTINGS.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "set_brightness",
                    description = "Ajusta el brillo de pantalla entre 0 y 255 vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("value", propInt("Valor de brillo 0 a 255")),
                    required = listOf("value")
                )
            )
            array.put(
                toolSchema(
                    name = "set_dnd",
                    description = "Configura el modo No Molestar vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("mode", propString("off, priority, total_silence o alarms_only")),
                    required = listOf("mode")
                )
            )
            array.put(
                toolSchema(
                    name = "get_system_setting",
                    description = "Lee un ajuste seguro permitido del sistema vía Shizuku.",
                    properties = JSONObject()
                        .put("namespace", propString("system, global o secure"))
                        .put("key", propString("Clave permitida")),
                    required = listOf("namespace", "key")
                )
            )
            array.put(
                toolSchema(
                    name = "set_system_setting",
                    description = "Modifica un ajuste seguro permitido del sistema vía Shizuku (requiere confirmación).",
                    properties = JSONObject()
                        .put("namespace", propString("system o global"))
                        .put("key", propString("screen_off_timeout, accelerometer_rotation, screen_brightness_mode, font_scale, window_animation_scale, transition_animation_scale, animator_duration_scale o haptic_feedback_enabled"))
                        .put("value", propString("Nuevo valor numérico válido")),
                    required = listOf("namespace", "key", "value")
                )
            )
            array.put(
                toolSchema(
                    name = "toggle_dark_mode",
                    description = "Activa modo oscuro, modo claro o automático vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("mode", propString("yes, no o auto")),
                    required = listOf("mode")
                )
            )
            array.put(
                toolSchema(
                    name = "set_animation_speed",
                    description = "Acelera o restaura la velocidad de animaciones del sistema vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("scale", propString("0.0, 0.5, 1.0 o 1.5")),
                    required = listOf("scale")
                )
            )
            array.put(
                toolSchema(
                    name = "set_screen_timeout",
                    description = "Cambia el tiempo de apagado automático de pantalla en segundos vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("seconds", propInt("Entre 15 y 1800 segundos")),
                    required = listOf("seconds")
                )
            )
            array.put(
                toolSchema(
                    name = "set_auto_rotate",
                    description = "Activa o desactiva la rotación automática de pantalla vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para bloquear")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_font_scale",
                    description = "Ajusta la escala tipográfica del sistema entre 0.85 y 1.45 vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("scale", propString("Número entre 0.85 y 1.45")),
                    required = listOf("scale")
                )
            )
        }
        if (ConsentCategory.NETWORK_POWER.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "toggle_wifi",
                    description = "Activa o desactiva Wi-Fi vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "toggle_bluetooth",
                    description = "Activa o desactiva Bluetooth vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_mobile_data",
                    description = "Activa o desactiva datos móviles vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_nfc",
                    description = "Activa o desactiva NFC vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_low_power",
                    description = "Activa o desactiva el modo ahorro de energía vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_stay_awake",
                    description = "Mantiene la pantalla encendida mientras carga vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para normal")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "set_airplane_mode",
                    description = "Activa o desactiva modo avión vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("enabled", propBool("true para activar, false para desactivar")),
                    required = listOf("enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "battery_whitelist",
                    description = "Excluye un paquete de usuario de restricciones Doze vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "set_standby_bucket",
                    description = "Ajusta el bucket de reposo de batería de una app de usuario vía Shizuku (requiere confirmación).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("bucket", propString("active, working_set, frequent, rare o restricted")),
                    required = listOf("package", "bucket")
                )
            )
        }
        if (ConsentCategory.APPS_PACKAGES.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "stop_app",
                    description = "Detiene forzadamente una aplicación de usuario no protegida vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "kill_background_app",
                    description = "Libera procesos en segundo plano de una app no protegida (am kill) vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
            array.put(
                toolSchema(
                    name = "set_app_enabled",
                    description = "Habilita o deshabilita una app de usuario vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("enabled", propBool("true para habilitar, false para deshabilitar")),
                    required = listOf("package", "enabled")
                )
            )
            array.put(
                toolSchema(
                    name = "get_app_info",
                    description = "Consulta metadatos de versión e instalación de un paquete vía Shizuku.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
        }
        if (ConsentCategory.DIAGNOSTICS_CAPTURE.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "get_foreground_app",
                    description = "Devuelve el paquete actualmente visible en primer plano vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_battery_info",
                    description = "Consulta nivel, temperatura, voltaje, carga y salud de batería mediante dumpsys battery vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_system_telemetry",
                    description = "Obtiene memoria RAM libre/total, espacio en almacenamiento /data y estado térmico vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "list_running_tasks",
                    description = "Lista las aplicaciones recientes no sensibles activas vía Shizuku.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "get_ui_dump",
                    description = "Inspecciona la jerarquía visible actual de pantalla (uiautomator dump) y devuelve elementos interactivos con coordenadas centrales (x, y).",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
            array.put(
                toolSchema(
                    name = "capture_screen_meta",
                    description = "Verifica una captura de pantalla puntual vía Shizuku sobre apps no sensibles y devuelve su tamaño y estado.",
                    properties = JSONObject(),
                    required = emptyList()
                )
            )
        }
        if (ConsentCategory.UI_INPUT.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "input_tap",
                    description = "Ejecuta un toque en coordenadas (x, y) sobre aplicaciones no sensibles vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("x", propInt("Coordenada X"))
                        .put("y", propInt("Coordenada Y")),
                    required = listOf("x", "y")
                )
            )
            array.put(
                toolSchema(
                    name = "input_swipe",
                    description = "Desliza entre (x1, y1) y (x2, y2) sobre aplicaciones no sensibles vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("x1", propInt("Inicio X"))
                        .put("y1", propInt("Inicio Y"))
                        .put("x2", propInt("Fin X"))
                        .put("y2", propInt("Fin Y"))
                        .put("duration_ms", propInt("Duración en ms entre 80 y 1500")),
                    required = listOf("x1", "y1", "x2", "y2")
                )
            )
            array.put(
                toolSchema(
                    name = "input_keyevent",
                    description = "Envía un código de tecla numérico válido vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("code", propInt("Código keyevent entre 1 y 300")),
                    required = listOf("code")
                )
            )
            array.put(
                toolSchema(
                    name = "input_text",
                    description = "Escribe texto ASCII simple en el campo enfocado vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject().put("text", propString("Texto ASCII de máximo 120 caracteres")),
                    required = listOf("text")
                )
            )
            array.put(
                toolSchema(
                    name = "type_text_smart",
                    description = "Escribe rápido como humano en el campo enfocado preservando acentos y ñ (requiere confirmación).",
                    properties = JSONObject()
                        .put("text", propString("Texto completo a escribir"))
                        .put("mode", propString("smart o human_keys")),
                    required = listOf("text")
                )
            )
            array.put(
                toolSchema(
                    name = "press_nav_key",
                    description = "Ejecuta una tecla o acción rápida del sistema vía Shizuku (requiere confirmación).",
                    properties = JSONObject().put("action", propString("home, back, recents, enter, backspace, tab, paste, lock, wake, notifications o quick_settings")),
                    required = listOf("action")
                )
            )
        }
        if (ConsentCategory.APP_PERMISSIONS.id in consentedCategories) {
            array.put(
                toolSchema(
                    name = "grant_permission",
                    description = "Otorga un permiso en tiempo de ejecución a una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("permission", propString("Permiso android.permission.NOMBRE")),
                    required = listOf("package", "permission")
                )
            )
            array.put(
                toolSchema(
                    name = "revoke_permission",
                    description = "Revoca un permiso en tiempo de ejecución de una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("permission", propString("Permiso android.permission.NOMBRE")),
                    required = listOf("package", "permission")
                )
            )
            array.put(
                toolSchema(
                    name = "set_appops",
                    description = "Configura una operación AppOps en una app no financiera vía Shizuku (requiere confirmación biométrica).",
                    properties = JSONObject()
                        .put("package", propString("Nombre exacto de paquete"))
                        .put("op", propString("Nombre AppOps en MAYÚSCULAS"))
                        .put("mode", propString("allow, deny, default o ignore")),
                    required = listOf("package", "op", "mode")
                )
            )
            array.put(
                toolSchema(
                    name = "get_app_permissions",
                    description = "Audita permisos concedidos y denegados de un paquete vía Shizuku.",
                    properties = JSONObject().put("package", propString("Nombre exacto de paquete")),
                    required = listOf("package")
                )
            )
        }
        return array
    }

    private fun toolSchema(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject {
        return JSONObject()
            .put("type", "function")
            .put(
                "function",
                JSONObject()
                    .put("name", name)
                    .put("description", description)
                    .put(
                        "parameters",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", properties)
                            .put("required", JSONArray(required))
                    )
            )
    }

    private fun propString(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun propInt(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun propBool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
}

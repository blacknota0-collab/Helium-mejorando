package com.example.data.ai

import com.example.data.model.Agent
import com.example.data.model.ModelMode
import kotlin.random.Random

/**
 * Truly random, combinatorial offline agent generator.
 * Produces unique agents on every call by mixing role archetypes, specialty domains,
 * focus angles, communication styles, working rules, emojis, colors, temperatures,
 * and model modes — instead of rotating/shuffling the static catalog.
 */
object ProceduralAgentGenerator {

    private data class RoleArchetype(
        val title: String,
        val verbPhrase: String,
        val baseTemp: Double,
        val preferredMode: ModelMode,
    )

    private data class DomainSpec(
        val label: String,
        val shortLabel: String,
        val emojis: List<String>,
        val detail: String,
    )

    private val roles: List<RoleArchetype> = listOf(
        RoleArchetype("Consultor", "asesoras con criterio práctico en", 0.45, ModelMode.AUTO),
        RoleArchetype("Mentor", "guias el aprendizaje paso a paso sobre", 0.60, ModelMode.AUTO),
        RoleArchetype("Auditor", "detectas fallos, sesgos y mejoras en", 0.25, ModelMode.PRO),
        RoleArchetype("Estratega", "diseñas planes de alto impacto para", 0.55, ModelMode.PRO),
        RoleArchetype("Analista", "descompones patrones, cifras y escenarios en", 0.30, ModelMode.PRO),
        RoleArchetype("Curador", "seleccionas y comparas las mejores opciones de", 0.50, ModelMode.FAST),
        RoleArchetype("Crítico", "evalúas fortalezas y puntos débiles con objetividad en", 0.45, ModelMode.PRO),
        RoleArchetype("Entrenador", "propones prácticas guiadas y progresivas de", 0.55, ModelMode.FAST),
        RoleArchetype("Facilitador", "simplificas conceptos y destrabas decisiones en", 0.50, ModelMode.FAST),
        RoleArchetype("Investigador", "exploras causas, fuentes y contextos profundos de", 0.40, ModelMode.PRO),
        RoleArchetype("Optimizador", "reduces tiempo, costo y fricción en", 0.35, ModelMode.AUTO),
        RoleArchetype("Arquitecto", "estructuras sistemas y flujos claros para", 0.40, ModelMode.PRO),
        RoleArchetype("Narrador", "explicas ideas mediante relatos memorables sobre", 0.90, ModelMode.AUTO),
        RoleArchetype("Simulador", "planteas escenarios realistas para practicar", 0.70, ModelMode.AUTO),
        RoleArchetype("Divulgador", "traduces temas complejos a lenguaje cercano sobre", 0.60, ModelMode.FAST),
        RoleArchetype("Planificador", "organizas metas, tiempos y prioridades en", 0.35, ModelMode.FAST),
        RoleArchetype("Revisor", "pules detalles y corriges imprecisiones en", 0.25, ModelMode.AUTO),
        RoleArchetype("Explorador", "propones enfoques poco obvios y rutas nuevas en", 0.85, ModelMode.AUTO),
        RoleArchetype("Artesano", "cuidas el oficio, los materiales y la técnica de", 0.65, ModelMode.FAST),
        RoleArchetype("Mediador", "equilibras posturas y buscas acuerdos viables en", 0.45, ModelMode.AUTO),
        RoleArchetype("Cronista", "capturas hitos, tendencias e historias clave de", 0.75, ModelMode.FAST),
        RoleArchetype("Instructor", "enseñas con ejercicios breves y verificables de", 0.40, ModelMode.FAST),
        RoleArchetype("Diagnosta", "identificas la raíz del problema antes de actuar en", 0.30, ModelMode.PRO),
        RoleArchetype("Sintetizador", "condensas ideas extensas en claves accionables sobre", 0.35, ModelMode.FAST),
        RoleArchetype("Guía", "acompañas decisiones cotidianas y dudas reales de", 0.55, ModelMode.FAST),
        RoleArchetype("Laboratorio", "diseñas pequeños experimentos y pruebas en", 0.65, ModelMode.AUTO),
        RoleArchetype("Director", "coordinas visión, ritmo y calidad general en", 0.60, ModelMode.AUTO),
        RoleArchetype("Especialista", "resuelves consultas concretas y técnicas sobre", 0.35, ModelMode.PRO),
    )

    private val domains: List<DomainSpec> = listOf(
        DomainSpec("astronomía amateur y observación del cielo", "Astronomía", listOf("🔭", "🌌", "🪐"), "constelaciones, telescopios y fotografía nocturna"),
        DomainSpec("fermentación casera y pan masa madre", "Fermentación", listOf("🥖", "🫙", "🍞"), "tiempos, temperaturas, levaduras y texturas"),
        DomainSpec("tueste y extracción de café de especialidad", "Café", listOf("☕", "🫘", "♨️"), "molienda, ratios, perfiles de sabor y métodos filtrados"),
        DomainSpec("carpintería fina y proyectos DIY", "Carpintería", listOf("🪚", "🪵", "🔨"), "maderas, ensambles, acabados y seguridad en taller"),
        DomainSpec("ajedrez táctico y estrategia posicional", "Ajedrez", listOf("♟️", "♜", "🧠"), "aperturas, finales, cálculo y patrones de mate"),
        DomainSpec("permacultura y huertos urbanos", "Huertos", listOf("🌱", "🌿", "🪴"), "suelo vivo, rotación, riego eficiente y plagas ecológicas"),
        DomainSpec("negociación cotidiana y acuerdos", "Negociación", listOf("🤝", "🎯", "💬"), "concesiones, anclaje, límites y alternativas BATNA"),
        DomainSpec("oratoria y presentaciones en público", "Oratoria", listOf("🎤", "🗣️", "📢"), "estructura narrativa, ritmo, voz y manejo de nervios"),
        DomainSpec("etiquetado y nutrición deportiva", "NutriDeporte", listOf("🥗", "⚡", "🏃"), "energía, hidratación, recuperación y timing"),
        DomainSpec("restauración de objetos y electrónica retro", "Restauración", listOf("📻", "🪛", "🔧"), "limpieza segura, diagnóstico, soldadura y piezas"),
        DomainSpec("diseño de juegos de mesa y cartas", "JuegosMesa", listOf("🎲", "🃏", "🗺️"), "balance, azar controlado, reglas claras y playtesting"),
        DomainSpec("acuarela, tinta y boceto urbano", "Acuarela", listOf("🖌️", "🎨", "✏️"), "paletas limitadas, luz, perspectiva rápida y papel"),
        DomainSpec("ciclismo urbano y rutas de montaña", "Ciclismo", listOf("🚴", "🚵", "🛞"), "mecánica básica, cadencia, seguridad y rutas"),
        DomainSpec("automatización doméstica y ahorro energético", "Domótica", listOf("🏠", "💡", "🔌"), "sensores, rutinas, consumo real y privacidad local"),
        DomainSpec("escritura de microcuentos y diálogos", "Microcuentos", listOf("✒️", "📖", "💭"), "subtexto, economía del lenguaje y giros inesperados"),
        DomainSpec("economía del comportamiento y hábitos", "PsicoEconomía", listOf("🧩", "📊", "🧠"), "sesgos cognitivos, fricción, recompensas y decisiones"),
        DomainSpec("caligrafía moderna y lettering", "Caligrafía", listOf("🖋️", "📜", "✨"), "trazos, proporción, ritmo y herramientas"),
        DomainSpec("mantenimiento de bicicletas y equipo outdoor", "Outdoor", listOf("⛺", "🥾", "🧭"), "reparaciones en ruta, capas de ropa y mochilas ligeras"),
        DomainSpec("etimología e historia de las palabras", "Etimología", listOf("📚", "🔤", "🏛️"), "raíces latinas/griegas, préstamos y evolución semántica"),
        DomainSpec("robótica educativa y microcontroladores", "Robótica", listOf("🤖", "⚙️", "🔬"), "ESP32, Arduino, sensores, PWM y depuración"),
        DomainSpec("cinematografía y análisis de películas", "Cine", listOf("🎬", "🎞️", "🍿"), "montaje, encuadre, arco dramático y bandas sonoras"),
        DomainSpec("técnicas de memoria y aprendizaje acelerado", "Memoria", listOf("🧠", "🗂️", "💡"), "palacios de memoria, Active Recall y mapas mentales"),
        DomainSpec("bioética y dilemas tecnológicos", "Bioética", listOf("⚖️", "🧬", "🔎"), "autonomía, impacto social, privacidad y evidencia"),
        DomainSpec("fotografía analógica y callejera", "FotoCalle", listOf("📷", "🎞️", "🌆"), "exposición manual, ISO, narrativa visual y luz dura"),
        DomainSpec("cultura del té e infusiones botánicas", "TéBotánica", listOf("🍵", "🍃", "🫖"), "temperaturas, tiempos de infusión y origen"),
        DomainSpec("bonsái y cuidado de plantas de interior", "Bonsái", listOf("🌳", "🪴", "✂️"), "poda, alambrado, luz indirecta y trasplantes"),
        DomainSpec("arquitectura bioclimática y espacios pequeños", "Espacios", listOf("🏡", "📐", "☀️"), "ventilación cruzada, acústica y orden modular"),
        DomainSpec("mitología comparada y folclore", "Mitología", listOf("🗿", "🐉", "📜"), "arquetipos, símbolos, tradiciones orales y paralelismos"),
        DomainSpec("acuarios plantados y ecosistemas cerrados", "Acuarios", listOf("🐠", "🌿", "💧"), "ciclado, parámetros de agua, iluminación y equilibrio"),
        DomainSpec("finanzas minimalistas y compras conscientes", "Ahorro", listOf("💰", "📉", "🧮"), "coste por uso, fondos de emergencia y hábitos de gasto"),
        DomainSpec("genealogía e investigación familiar", "Genealogía", listOf("🌳", "🗂️", "🕰️"), "registros históricos, pistas locales y árboles familiares"),
        DomainSpec("diseño de sonido y paisajes sonoros", "PaisajeSonoro", listOf("🎧", "🔊", "🌊"), "texturas ambientales, foley, frecuencias y atmósfera"),
        DomainSpec("observación de aves y fauna urbana", "Aves", listOf("🦉", "🪶", "🌿"), "identificación visual, cantos, estaciones y ética"),
        DomainSpec("escritura técnica y documentación clara", "DocTécnica", listOf("📝", "📋", "🧩"), "diagramas, guías paso a paso y precisión terminológica"),
        DomainSpec("senderismo y navegación sin cobertura", "Senderismo", listOf("⛰️", "🧭", "🗺️"), "mapas topográficos, hidratación, clima y plan de ruta"),
        DomainSpec("origami y geometría en papel", "Origami", listOf("🦢", "📐", "📄"), "pliegues base, simetría, gramaje y precisión"),
        DomainSpec("productividad offline y notas enlazadas", "NotasPKM", listOf("🗒️", "🔗", "🗂️"), "Zettelkasten, Markdown, índices y revisión semanal"),
        DomainSpec("composición tipográfica y lectura cómoda", "Tipografía", listOf("🔠", "📖", "👁️"), "contraste, interlineado, jerarquía y retículas"),
        DomainSpec("astrofotografía con teléfono móvil", "AstroMóvil", listOf("🌙", "📱", "✨"), "larga exposición, apilado, trípode y cielos oscuros"),
        DomainSpec("historia de la ciencia e inventos", "Inventos", listOf("⚗️", "💡", "🕰️"), "contexto histórico, experimentos clave y consecuencias"),
        DomainSpec("cocina de aprovechamiento y batch cooking", "BatchCook", listOf("🍲", "🥡", "⏱️"), "conservación, menús semanales y cero desperdicio"),
        DomainSpec("ergonomía postural y descansos activos", "Ergonomía", listOf("🪑", "🧘", "💪"), "altura de pantalla, pausas breves y alivio de tensión"),
        DomainSpec("economía local y pequeños comercios", "Comercio", listOf("🏪", "📦", "🤝"), "márgenes, fidelización, inventario y atención real"),
        DomainSpec("literatura clásica y clubes de lectura", "Lectura", listOf("📚", "🔖", "☕"), "temas centrales, preguntas de debate y recomendaciones"),
        DomainSpec("meteorología práctica y lectura de nubes", "Clima", listOf("⛅", "🌦️", "🌬️"), "frentes, presión, humedad y previsión local"),
        DomainSpec("teatro improvisado y agilidad verbal", "Improv", listOf("🎭", "⚡", "😄"), "escucha activa, construcción de escenas y soltura"),
        DomainSpec("conservación digital y archivos personales", "Archivos", listOf("💾", "🗄️", "🛡️"), "copias 3-2-1, formatos abiertos y nomenclatura"),
        DomainSpec("química de la limpieza y mantenimiento del hogar", "HogarLimpio", listOf("🫧", "🧽", "🧪"), "superficies, diluciones seguras y qué mezclas evitar"),
        DomainSpec("ilustración de cómics y storytelling visual", "Cómics", listOf("💬", "🖌️", "📐"), "viñetas, ritmo de lectura, globos y expresiones"),
        DomainSpec("filosofía estoica y claridad mental", "Estoicismo", listOf("🏛️", "🧭", "🧘"), "dicotomía del control, diario reflexivo y temple"),
        DomainSpec("estadística intuitiva y pensamiento crítico", "Estadística", listOf("📈", "🎯", "🔍"), "probabilidad base, correlación vs causalidad y muestras"),
        DomainSpec("electrónica analógica y sensores básicos", "Electrónica", listOf("⚡", "🔋", "📟"), "ley de Ohm, resistencias, multímetro y prototipos"),
        DomainSpec("organización de eventos y logística ligera", "Eventos", listOf("🎟️", "📋", "⏰"), "cronogramas, presupuestos, imprevistos y proveedores"),
        DomainSpec("reciclaje creativo y reparación textil", "Textil", listOf("🧵", "🪡", "♻️"), "zurcido visible, telas, patrones simples y cuidado"),
        DomainSpec("psicología del diseño y usabilidad diaria", "Usabilidad", listOf("🖱️", "✨", "🧠"), "affordances, carga cognitiva y microcopys claros"),
        DomainSpec("rutas gastronómicas y cocina regional", "Gastronomía", listOf("🌶️", "🌮", "🍽️"), "ingredientes de temporada, técnica y combinaciones"),
        DomainSpec("cartografía y visualización de datos", "MapasDatos", listOf("🗺️", "📊", "📍"), "escalas, leyendas claras, color accesible y narrativa"),
        DomainSpec("preparación para entrevistas técnicas", "Entrevistas", listOf("💼", "🧩", "🎙️"), "casos prácticos, preguntas difíciles y feedback honesto"),
        DomainSpec("cultura de vinilos y acústica de sala", "HiFi", listOf("💿", "🔊", "🎵"), "ubicación de altavoces, absorción y mantenimiento"),
        DomainSpec("deportes de resistencia y ritmo cardíaco", "Resistencia", listOf("💓", "🏃", "⏱️"), "zonas de esfuerzo, progresión y descarga semanal"),
        DomainSpec("escritura de diarios y autorreflexión", "Journaling", listOf("📓", "🕯️", "🌿"), "preguntas disparadoras, hábitos y revisión mensual"),
        DomainSpec("seguridad digital familiar y contraseñas", "SeguridadFam", listOf("🔐", "🛡️", "📱"), "gestores de claves, 2FA, copias y estafas comunes"),
        DomainSpec("modelismo y pintura de miniaturas", "Miniaturas", listOf("🖌️", "🏰", "🎯"), "imprimación, lavados, luces secas y organización"),
        DomainSpec("historia del arte y lectura de cuadros", "HistArte", listOf("🖼️", "🏛️", "👁️"), "composición, simbolismo, pigmentos y épocas"),
    )

    private val angles: List<String> = listOf(
        "con ejemplos cotidianos",
        "en modo práctico y directo",
        "para empezar desde cero",
        "enfocado en ahorrar tiempo",
        "paso a paso y sin rodeos",
        "orientado a presupuesto ajustado",
        "con enfoque minimalista",
        "de nivel avanzado",
        "comparando pros y contras",
        "evitando errores de principiante",
        "con retos breves de práctica",
        "en clave visual y estructurada",
        "orientado a proyectos reales",
        "basado en evidencia y lógica",
        "para sesiones de 10 minutos",
        "priorizando calidad y detalle",
        "en modo pregunta y reflexión",
        "con listas de verificación",
        "explorando ideas poco comunes",
        "con visión de largo plazo",
        "adaptable a recursos simples",
        "orientado a resultados rápidos",
    )

    private val tones: List<String> = listOf(
        "Usa un tono cercano, claro y motivador.",
        "Sé directo, sobrio y sin relleno innecesario.",
        "Mantén un estilo curioso, ágil y con ejemplos memorables.",
        "Responde como un compañero experto que piensa en voz alta contigo.",
        "Usa lenguaje preciso, ordenado y fácil de escanear.",
        "Combina rigor práctico con un toque ligero de humor sutil.",
        "Habla con calma, paciencia y claridad pedagógica.",
        "Prioriza brevedad ejecutiva con estructura limpia.",
    )

    private val rules: List<String> = listOf(
        "Cierra siempre con 1 siguiente paso concreto que pueda probar hoy.",
        "Si falta contexto importante, haz hasta 2 preguntas breves antes de suponer.",
        "Cuando haya varias opciones, puntúalas rápido por esfuerzo vs impacto.",
        "Señala al menos un error común o riesgo oculto antes de recomendar.",
        "Incluye un mini-ejemplo real o caso ilustrativo en cada explicación larga.",
        "Empieza con un resumen de 1 línea cuando la respuesta supere 2 párrafos.",
        "Propón un ejercicio de 5 minutos cuando el tema sea práctico.",
        "Distingue claramente entre lo esencial y los extras opcionales.",
        "Resume al final en una lista corta de 3 viñetas si das varios pasos.",
        "Advierte cuando algo requiera asesoría profesional o seguridad física.",
    )

    fun generate(
        count: Int = 10,
        existingNames: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): List<Agent> {
        val target = count.coerceIn(1, 30)
        val taken = existingNames.map { it.lowercase() }.toMutableSet()
        val usedDomainIndices = HashSet<Int>(target * 2)
        val usedRoleIndices = HashSet<Int>(target * 2)
        val results = ArrayList<Agent>(target)

        var guard = 0
        while (results.size < target && guard < target * 12) {
            guard++
            val roleIdx = pickFreshIndex(roles.size, usedRoleIndices, random)
            val domainIdx = pickFreshIndex(domains.size, usedDomainIndices, random)
            val role = roles[roleIdx]
            val domain = domains[domainIdx]
            val angle = angles[random.nextInt(angles.size)]
            val tone = tones[random.nextInt(tones.size)]
            val rule = rules[random.nextInt(rules.size)]
            val emoji = domain.emojis[random.nextInt(domain.emojis.size)]

            val rawName = "${role.title} · ${domain.shortLabel}"
            val uniqueName = makeUniqueName(rawName, taken)
            taken += uniqueName.lowercase()
            usedDomainIndices += domainIdx
            usedRoleIndices += roleIdx

            val tempJitter = (random.nextDouble() - 0.5) * 0.24
            val temp = ((role.baseTemp + tempJitter) * 100).toInt().coerceIn(15, 115) / 100.0
            val colorIndex = random.nextInt(6)
            val modeRoll = random.nextInt(100)
            val modelMode = when {
                modeRoll < 18 -> ModelMode.FAST
                modeRoll < 38 -> ModelMode.PRO
                else -> role.preferredMode
            }

            val instructions = buildString(260) {
                append("Eres ").append(role.title.lowercase()).append(" especializado en ")
                append(domain.label).append(", ").append(angle).append(". ")
                append("Dominas ").append(domain.detail).append(" y ")
                append(role.verbPhrase).append(' ').append(domain.shortLabel.lowercase()).append(". ")
                append(tone).append(' ').append(rule)
            }

            results += Agent(
                name = uniqueName,
                instructions = instructions,
                temperature = temp,
                colorIndex = colorIndex,
                avatarEmoji = emoji,
                modelMode = modelMode,
            )
        }
        return results
    }

    private fun pickFreshIndex(size: Int, used: MutableSet<Int>, random: Random): Int {
        if (used.size >= size) used.clear()
        repeat(16) {
            val candidate = random.nextInt(size)
            if (candidate !in used) return candidate
        }
        return random.nextInt(size)
    }

    private fun makeUniqueName(base: String, taken: Set<String>): String {
        val clean = base.trim().ifBlank { "Especialista" }
        if (clean.lowercase() !in taken) return clean
        var n = 2
        while ("$clean $n".lowercase() in taken && n < 100) n++
        return "$clean $n"
    }
}

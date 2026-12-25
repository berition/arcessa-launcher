package com.psyberition.arcessa.data

/**
 * System > Import / Export (#72): the settings as a small JSON file the user saves or opens through the
 * system file picker. Pure (its own tiny JSON reader and writer), so it is unit tested on every flavor.
 *
 * Never in the file, and never changed by an import: the hidden apps list, the hidden-apps lock and PIN
 * (those live in their own preferences file, which is not read at all), any key that names a PIN or lock,
 * and the history. Rows of the other files that belong to a hidden app (its custom name, its tags) are left
 * out too, and an import keeps whatever is there for hidden apps.
 */
object SettingsBackup {
    const val FORMAT = "arcessa-settings"
    const val VERSION = 1
    const val MIME = "application/json"
    const val FILE_NAME = "arcessa-settings.json"

    /** Set once the user ticks "Don't show again" on the security notice. Never exported. */
    const val PREF_NOTICE_HIDDEN = "import_export_notice_hidden"

    /** The preferences files that hold settings. The hidden-apps lock file is deliberately not one of them. */
    const val MAIN = "arcessa"
    val FILES = listOf(MAIN, "arcessa_app_names", "arcessa_app_tags", "arcessa_tag_names")

    enum class Kind { B, I, L, F, S, Set }

    fun kindOf(value: Value): Kind = when (value) {
        is Value.B -> Kind.B
        is Value.I -> Kind.I
        is Value.L -> Kind.L
        is Value.F -> Kind.F
        is Value.S -> Kind.S
        is Value.Strings -> Kind.Set
    }

    private val GRID_SURFACES = listOf("home", "dock", "history", "drawer", "results", "hidden_apps", "settings")
    private val AREAS = listOf("cards", "home", "dock", "search", "drawer")

    /**
     * Every key the "arcessa" settings file may hold, with the type it is stored as. An import checks each
     * known key against this, whether or not the key is stored yet, and drops any key that isn't listed
     * (or protected), so a crafted file can never write a value the app would crash reading.
     */
    val MAIN_SCHEMA: Map<String, Kind> = buildMap {
        fun keys(kind: Kind, vararg names: String) = names.forEach { put(it, kind) }
        keys(
            Kind.B,
            "force_portrait", "single_column", "left_handed", "dock_rows_auto",
            "exclude_favorites", "show_favorites_in_history", SurfaceStyle.PREF_BORDER, "drawer_exclude_favorites",
            "add_new_apps_to_history", "icon_large", "icon_force", "colored_cards", "search_contacts",
            "search_shortcuts", "search_device_settings", "favorites_logical_order", "favorites_slots_migrated",
            "home_mode_migrated", "home_seed_pending", "home_cells_migrated", "grid_size_migrated",
            "grid_hidden_migrated", "name_tags_default", "name_tags_auto_migrated", "search_music_migration_073",
            "tutorial_seen_basics", "tutorial_seen_tag_editor", ShowHistoryOnOpen.PREF,
        )
        keys(Kind.I, "dock_rows", SurfaceStyle.PREF_CUSTOM_COLOR, "card_custom_color")
        for (surface in GRID_SURFACES) {
            put("grid_columns_" + surface, Kind.I)
            put("grid_rows_" + surface, Kind.I)
            put("grid_labels_" + surface, Kind.B)
        }
        for (area in AREAS) {
            if (area != "cards") {
                put("surface_style_" + area, Kind.S)
                put("surface_custom_color_" + area, Kind.I)
            }
            put("surface_border_" + area, Kind.B)
        }
        keys(
            Kind.S,
            "icon_pack", "icon_shape", "card_background", "dock_sort", "home_mode", "surface_style",
            "default_search", "launcher_default_call", "launcher_default_message", AppVisibilityStore.PREF_EXCLUDED,
            "favorites", "home_layout", "seen_launchable_packages", "launch_counts", "links_json",
            "contact_photo_picks", "shortcut_choices",
        )
        put("search_apps_enabled", Kind.Set)
    }

    /** The type [key] is stored as in [file], or null for a key the app doesn't know. */
    fun expectedKind(file: String, key: String): Kind? = when (file) {
        MAIN -> MAIN_SCHEMA[key]
        "arcessa_app_names", "arcessa_app_tags" -> Kind.S
        "arcessa_tag_names" -> if (key == "names") Kind.S else null
        else -> null
    }

    /**
     * Whether [value] may be imported for [key] in [file]: the schema's kind, except an area's Border
     * (#101), which is a yes/no for On/Off or the text "auto" for Auto.
     */
    fun accepts(file: String, key: String, value: Value): Boolean {
        val expected = expectedKind(file, key) ?: return false
        if (kindOf(value) == expected) return true
        return file == MAIN && isAreaBorder(key) && value is Value.S && value.v == SurfaceArea.BORDER_AUTO
    }

    private fun isAreaBorder(key: String): Boolean =
        AREAS.any { key == "surface_border_" + it }

        /** Settings that list apps and so can name hidden ones: favorites and the home layout by link key, seen packages by package id. */
    const val PREF_FAVORITES = "favorites"
    const val PREF_HOME_LAYOUT = "home_layout"
    const val PREF_SEEN_PACKAGES = "seen_launchable_packages"

    /** Files keyed by app: a hidden app's row is never exported or replaced. */
    private val APP_KEYED = setOf("arcessa_app_names", "arcessa_app_tags")

    /** Keys never exported or imported. */
    val EXCLUDED_KEYS = setOf(AppVisibilityStore.PREF_HIDDEN, HiddenAppsLock.LEGACY_PREF_DEVICE_LOCK, HistoryStore.PREF_HISTORY, PREF_NOTICE_HIDDEN)

    /** True for a key that must never leave the device or be overwritten: the excluded keys, and any key naming a PIN, lock, password or secret. */
    fun isProtected(key: String): Boolean {
        if (key in EXCLUDED_KEYS) return true
        val words = key.lowercase().split('_', '.', '-')
        return words.any { it == "pin" || it == "lock" || it == "password" || it == "secret" || it == "hidden" && words.contains("apps") && words.size == 2 }
    }

    sealed interface Value {
        data class B(val v: Boolean) : Value
        data class I(val v: Int) : Value
        data class L(val v: Long) : Value
        data class F(val v: Float) : Value
        data class S(val v: String) : Value
        data class Strings(val v: Set<String>) : Value

        companion object {
            /** A SharedPreferences value, or null for a type that isn't stored. */
            fun of(raw: Any?): Value? = when (raw) {
                is Boolean -> B(raw)
                is Int -> I(raw)
                is Long -> L(raw)
                is Float -> F(raw)
                is String -> S(raw)
                is Set<*> -> Strings(raw.filterIsInstance<String>().toSet())
                else -> null
            }
        }
    }

    data class Backup(val appVersion: String, val files: Map<String, Map<String, Value>>)

    /**
     * Border (#75): the one-time migration turns a missing [SurfaceStyle.PREF_BORDER] on for a saved Transparent
     * style. So a file always carries the Border its settings show (a missing one is written as the migration
     * would settle it), and an import always leaves Border saved, so the migration never runs on it again and
     * can't flip it. A Border in the file always wins; a missing one is settled from the file's own style,
     * as the old version the file came from would have shown it.
     */

    /** What [file] exports from its current [all] values, given the [hidden] app keys. */
    fun exportable(file: String, all: Map<String, Value>, hidden: Set<String>, concealedPackages: Set<String> = emptySet()): Map<String, Value> {
        val out = all.filterKeys { key -> !isProtected(key) && expectedKind(file, key) != null && !(file in APP_KEYED && key in hidden) }
            .mapValues { (key, value) -> if (file == MAIN) stripHidden(key, value, hidden, concealedPackages) else value }
        if (file != MAIN || out[SurfaceStyle.PREF_BORDER] is Value.B) return out
        return out + (SurfaceStyle.PREF_BORDER to Value.B(SurfaceStyle.migrateBorder(null, (out[PREF_SURFACE_STYLE] as? Value.S)?.v)))
    }

    /** The key of the app-wide Surface style, which the Border migration looks at. */
    private const val PREF_SURFACE_STYLE = "surface_style"

    /**
     * Whether the link key [key] on the dock or home pages belongs to a hidden app: the app itself, or a
     * shortcut of a package whose every launcher activity is hidden ([concealedPackages]).
     */
    fun isHiddenItem(key: String, hidden: Set<String>, concealedPackages: Set<String>): Boolean {
        AppVisibility.appKeyOf(key)?.let { return it in hidden }
        AppVisibility.shortcutPackage(key)?.let { return it in concealedPackages }
        return false
    }

    /** The package a hidden app key ("package/class#user") belongs to. */
    private fun hiddenPackage(appKey: String): String = appKey.substringBefore('/')

    private fun concealed(hidden: Set<String>, concealedPackages: Set<String>): Set<String> =
        concealedPackages + hidden.map(::hiddenPackage)

    /** Lists of apps may name hidden apps; they are left out of the file (a hidden dock or home item leaves its slot empty). */
    private fun stripHidden(key: String, value: Value, hidden: Set<String>, concealedPackages: Set<String>): Value {
        if (value !is Value.S || hidden.isEmpty()) return value
        return when (key) {
            AppVisibilityStore.PREF_EXCLUDED -> Value.S(AppVisibility.encode(AppVisibility.decode(value.v) - hidden))
            PREF_FAVORITES -> Value.S(
                Favorites.encode(Favorites.decode(value.v).map { if (it != HomeLayout.EMPTY && isHiddenItem(it, hidden, concealedPackages)) HomeLayout.EMPTY else it }),
            )
            PREF_HOME_LAYOUT -> Value.S(
                HomeLayout.encode(HomeLayout.decode(value.v).map { page -> page.map { if (it != HomeLayout.EMPTY && isHiddenItem(it, hidden, concealedPackages)) HomeLayout.EMPTY else it } }),
            )
            PREF_SEEN_PACKAGES -> {
                val gone = concealed(hidden, concealedPackages)
                Value.S(NewApps.encode(NewApps.decode(value.v).filter { it.substringBeforeLast('#') !in gone }.toSet()))
            }
            else -> value
        }
    }

    /**
     * On import, the hidden apps' own entries stay as they are on this device: a hidden dock or home item
     * goes back into its slot when that slot is free (otherwise it is added at the end), and the seen
     * packages of hidden packages are kept.
     */
    private fun keepHidden(key: String, current: Value?, incoming: Value, hidden: Set<String>, concealedPackages: Set<String>): Value {
        if (hidden.isEmpty() || incoming !is Value.S) return incoming
        val currentText = (current as? Value.S)?.v
        return when (key) {
            PREF_FAVORITES -> Value.S(Favorites.encode(restoreSlots(Favorites.decode(currentText), Favorites.decode(incoming.v), hidden, concealedPackages)))
            PREF_HOME_LAYOUT -> {
                val before = HomeLayout.decode(currentText)
                val after = HomeLayout.decode(incoming.v).mapIndexed { i, page -> restoreSlots(before.getOrElse(i) { emptyList() }, page, hidden, concealedPackages) }
                val extra = before.drop(after.size).map { page -> page.map { if (it != HomeLayout.EMPTY && isHiddenItem(it, hidden, concealedPackages)) it else HomeLayout.EMPTY } }
                    .dropLastWhile { page ->
                        HomeLayout.slotsOf(page).all { it == HomeLayout.EMPTY } && !HomeLayout.isKept(page) && !HomeLayout.isHome(page)
                    }
                Value.S(HomeLayout.encode(after + extra))
            }
            PREF_SEEN_PACKAGES -> {
                val gone = concealed(hidden, concealedPackages)
                val kept = NewApps.decode(currentText).filter { it.substringBeforeLast('#') in gone }
                val fromFile = NewApps.decode(incoming.v).filter { it.substringBeforeLast('#') !in gone }
                Value.S(NewApps.encode((fromFile + kept).toSet()))
            }
            else -> incoming
        }
    }

    private fun restoreSlots(current: List<String>, incoming: List<String>, hidden: Set<String>, concealedPackages: Set<String>): List<String> {
        // A file can't place hidden apps: any it names is dropped (its slot left empty).
        // A kept page's mark is no slot: set it aside, restore the slots, and put the mark back after them.
        val kept = HomeLayout.isKept(incoming) || HomeLayout.isKept(current)
        val home = HomeLayout.isHome(incoming) || HomeLayout.isHome(current)
        val out = HomeLayout.slotsOf(incoming).map { if (it != HomeLayout.EMPTY && isHiddenItem(it, hidden, concealedPackages)) HomeLayout.EMPTY else it }.toMutableList()
        HomeLayout.slotsOf(current).forEachIndexed { i, key ->
            if (key == HomeLayout.EMPTY || !isHiddenItem(key, hidden, concealedPackages) || key in out) return@forEachIndexed
            when {
                i < out.size && out[i] == HomeLayout.EMPTY -> out[i] = key
                i <= out.size -> out.add(i, key)
                else -> out.add(key)
            }
        }
        return HomeLayout.withHome(HomeLayout.withKept(out, kept), home)
    }

    /**
     * The writes that turn [current] into the backup's [incoming] for [file]: every value from the file is
     * set, and any setting missing from the file keeps its current value. Protected keys and hidden apps'
     * rows stay exactly as they are. null = remove. A hidden app's history exclusion is kept.
     */
    fun plan(file: String, current: Map<String, Value>, incoming: Map<String, Value>, hidden: Set<String>, concealedPackages: Set<String> = emptySet()): Map<String, Value?> {
        // Shortcut and custom link label overrides are dropped on import (#106): those labels can't be renamed.
        val incoming = incoming.filterKeys { expectedKind(file, it) != null }
            .filterKeys { !(file == "arcessa_app_names" && LinkLabels.isLinkLabel(it)) }
        fun keep(key: String) = isProtected(key) || (file in APP_KEYED && key in hidden) || expectedKind(file, key) == null
        // Import only what the file contains: a key missing from the file keeps its current value.
        val out = LinkedHashMap<String, Value?>()
        for ((key, read) in incoming) {
            if (keep(key)) continue
            // A folder tile (#143) that names no valid tag can't be shown: its slot is left empty.
            val value = if (file == MAIN && key == PREF_HOME_LAYOUT && read is Value.S) {
                Value.S(HomeFolders.sanitizeLayout(read.v))
            } else if (file == MAIN && key == PREF_FAVORITES && read is Value.S) {
                // A dock folder (#143) that names no valid tag can't be shown: its slot is left empty.
                Value.S(HomeFolders.sanitizeDock(read.v))
            } else read
            out[key] = if (file == MAIN && key == AppVisibilityStore.PREF_EXCLUDED && value is Value.S) {
                val keptHidden = (current[key] as? Value.S)?.let { AppVisibility.decode(it.v) }.orEmpty() intersect hidden
                Value.S(AppVisibility.encode(AppVisibility.decode(value.v) - hidden + keptHidden))
            } else if (file == MAIN) keepHidden(key, current[key], value, hidden, concealedPackages) else value
        }
        // A backup from before "Show history on open" (#200) carries the old Home mode instead: History
        // ("off") restores the toggle on, Grid ("free_arrange") and Minimal ("minimal") restore it off.
        if (file == MAIN && ShowHistoryOnOpen.PREF !in incoming) {
            val mode = incoming[AppRepository.PREF_HOME_MODE] as? Value.S
            if (mode != null) out[ShowHistoryOnOpen.PREF] = Value.B(ShowHistoryOnOpen.fromLegacy(mode.v, newInstall = false))
        }
        if (file != MAIN || out[SurfaceStyle.PREF_BORDER] is Value.B) return out
        // No Border in the file (or not a yes/no). If the file brings its own Surface style, settle Border from
        // that style as the old version would have shown it, and save it so the migration never flips it.
        // If the file has no style either, it says nothing about the look, so the current Border stays as it is.
        val style = (incoming[PREF_SURFACE_STYLE] as? Value.S)?.v ?: return out
        return out + (SurfaceStyle.PREF_BORDER to Value.B(SurfaceStyle.migrateBorder(null, style)))
    }

    // ---- JSON ----

    fun encode(backup: Backup): String {
        val sb = StringBuilder()
        sb.append("{\n  \"format\": ").append(quote(FORMAT))
        sb.append(",\n  \"version\": ").append(VERSION)
        sb.append(",\n  \"appVersion\": ").append(quote(backup.appVersion))
        sb.append(",\n  \"files\": {")
        backup.files.entries.forEachIndexed { fi, (file, values) ->
            if (fi > 0) sb.append(',')
            sb.append("\n    ").append(quote(file)).append(": {")
            values.entries.sortedBy { it.key }.forEachIndexed { i, (key, value) ->
                if (i > 0) sb.append(',')
                sb.append("\n      ").append(quote(key)).append(": ").append(encodeValue(value))
            }
            sb.append(if (values.isEmpty()) "}" else "\n    }")
        }
        sb.append("\n  }\n}\n")
        return sb.toString()
    }

    private fun encodeValue(value: Value): String = when (value) {
        is Value.B -> "{\"t\": \"b\", \"v\": " + value.v + "}"
        is Value.I -> "{\"t\": \"i\", \"v\": " + value.v + "}"
        is Value.L -> "{\"t\": \"l\", \"v\": " + value.v + "}"
        is Value.F -> "{\"t\": \"f\", \"v\": " + value.v + "}"
        is Value.S -> "{\"t\": \"s\", \"v\": " + quote(value.v) + "}"
        is Value.Strings -> "{\"t\": \"set\", \"v\": [" + value.v.sorted().joinToString(", ") { quote(it) } + "]}"
    }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append(String.format("\\u%04x", c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    /** The backup in [text], or null when it isn't an Arcessa settings file this version can read. */
    fun decode(text: String): Backup? = try {
        decodeOrNull(text)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: StackOverflowError) {
        // Belt and braces: the depth cap below already stops runaway nesting.
        null
    }

    /** How deeply objects and arrays may nest. A settings file nests 4 deep (root, files, file, value or set). */
    const val MAX_DEPTH = 16

    /** The result of reading a file the user picked to import. */
    enum class ReadResult { Ok, NotBackup, Empty }

    /**
     * Checks a picked file: [ReadResult.NotBackup] when it isn't a readable Arcessa settings file (damaged,
     * foreign, or nested too deeply), [ReadResult.Empty] when it holds no settings at all (importing it
     * would only reset everything to defaults), otherwise [ReadResult.Ok].
     */
    /**
     * Settings that older versions saved and this one no longer has (#84: "history_max"). An import drops
     * them like any unknown key, but a file that holds only retired settings still counts as a settings
     * file, so it imports as a no-op instead of being refused as empty.
     */
    val RETIRED_MAIN_KEYS = setOf("history_max")

    fun check(text: String): ReadResult {
        val backup = decode(text) ?: return ReadResult.NotBackup
        val any = backup.files.any { (file, values) ->
            values.keys.any { !isProtected(it) && (expectedKind(file, it) != null || (file == MAIN && it in RETIRED_MAIN_KEYS)) }
        }
        return if (any) ReadResult.Ok else ReadResult.Empty
    }

    private fun decodeOrNull(text: String): Backup? {
        val root = Json(text).parse() as? Map<*, *> ?: return null
        if (root["format"] != FORMAT) return null
        val version = (root["version"] as? Number)?.toInt() ?: return null
        if (version > VERSION) return null
        val files = root["files"] as? Map<*, *> ?: return null
        return Backup(
            appVersion = root["appVersion"] as? String ?: "",
            files = files.entries.mapNotNull { (file, values) ->
                val name = file as? String ?: return@mapNotNull null
                if (name !in FILES) return@mapNotNull null
                val map = values as? Map<*, *> ?: return null
                // A value this version can't read refuses the whole file, so a damaged file never applies in part.
                name to map.entries.associate { (k, v) ->
                    val key = k as? String ?: return null
                    key to (decodeValue(v) ?: return null)
                }
            }.toMap(),
        )
    }

    private fun decodeValue(raw: Any?): Value? {
        val obj = raw as? Map<*, *> ?: return null
        val v = obj["v"]
        return when (obj["t"]) {
            "b" -> (v as? Boolean)?.let { Value.B(it) }
            "i" -> (v as? Number)?.let { Value.I(it.toInt()) }
            "l" -> (v as? Number)?.let { Value.L(it.toLong()) }
            "f" -> (v as? Number)?.let { Value.F(it.toFloat()) }
            "s" -> (v as? String)?.let { Value.S(it) }
            "set" -> (v as? List<*>)?.let { list -> Value.Strings(list.filterIsInstance<String>().toSet()) }
            else -> null
        }
    }

    /** A minimal JSON reader: objects, arrays, strings, numbers, booleans and null. Throws IllegalArgumentException on bad input. */
    private class Json(private val s: String) {
        private var i = 0

        private var depth = 0

        fun parse(): Any? {
            val v = value()
            ws()
            require(i == s.length) { "trailing data" }
            return v
        }

        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        private fun value(): Any? {
            ws()
            require(i < s.length) { "unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("bad value")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            require(s.startsWith(word, i)) { "bad literal" }
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            require(++depth <= MAX_DEPTH) { "nested too deeply" }
            val out = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (i < s.length && s[i] == '}') { i++; depth--; return out }
            while (true) {
                ws()
                require(i < s.length && s[i] == '"') { "key expected" }
                val k = str()
                ws()
                require(i < s.length && s[i] == ':') { "colon expected" }
                i++
                out[k] = value()
                ws()
                require(i < s.length) { "unexpected end" }
                if (s[i] == ',') { i++; continue }
                require(s[i] == '}') { "brace expected" }
                i++
                depth--
                return out
            }
        }

        private fun arr(): List<Any?> {
            require(++depth <= MAX_DEPTH) { "nested too deeply" }
            val out = ArrayList<Any?>()
            i++
            ws()
            if (i < s.length && s[i] == ']') { i++; depth--; return out }
            while (true) {
                out += value()
                ws()
                require(i < s.length) { "unexpected end" }
                if (s[i] == ',') { i++; continue }
                require(s[i] == ']') { "bracket expected" }
                i++
                depth--
                return out
            }
        }

        private fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "unterminated string" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(i < s.length) { "bad escape" }
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000c')
                            'u' -> {
                                require(i + 4 <= s.length) { "bad unicode" }
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("bad escape")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Number {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(start, i)
            return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
        }
    }
}

package com.cista.app.e2e.support

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.ui.theme.LocalCistaExtendedColors
import com.cista.app.ui.theme.LocalReducedMotion
import java.lang.reflect.Modifier

data class NamedColorScheme(
    val name: String,
    val scheme: ColorScheme
)

data class ExtendedColorPaletteSnapshot(
    val sourceName: String,
    val colorTokens: Map<String, Long>
)

/**
 * Zero-coupling pure-JVM reflection inspector for `com.cista.app.ui.theme` compiled palettes,
 * `LocalCistaExtendedColors`, and `LocalReducedMotion`.
 */
object ThemeReflector {

    private val themeClassCandidates = listOf(
        "com.cista.app.ui.theme.ColorKt",
        "com.cista.app.ui.theme.ThemeKt",
        "com.cista.app.ui.theme.CistaColors",
        "com.cista.app.ui.theme.CistaPalettes"
    )

    fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL

    private fun loadAvailableThemeClasses(): List<Class<*>> {
        return themeClassCandidates.mapNotNull { name ->
            runCatching { Class.forName(name) }.getOrNull()
        }
    }

    /**
     * Stage A: discovers any `(CistaThemePreset, Boolean) -> ColorScheme` (or swapped parameter order)
     * resolver function in `ColorKt`/`ThemeKt` and invokes it across all 7 presets x {Light, Dark}.
     */
    fun discoverResolvedPresetSchemes(): List<NamedColorScheme> {
        val results = mutableListOf<NamedColorScheme>()
        val classes = loadAvailableThemeClasses()

        for (clazz in classes) {
            val receiver = runCatching {
                clazz.declaredFields.firstOrNull { it.name == "INSTANCE" && Modifier.isStatic(it.modifiers) }
                    ?.apply { isAccessible = true }
                    ?.get(null)
            }.getOrNull()

            for (method in clazz.declaredMethods) {
                if (method.returnType != ColorScheme::class.java) continue
                val params = method.parameterTypes
                val isStatic = Modifier.isStatic(method.modifiers)
                if (!isStatic && receiver == null) continue
                val target = if (isStatic) null else receiver

                val matchesPresetBool = params.size == 2 &&
                    params[0] == CistaThemePreset::class.java &&
                    (params[1] == Boolean::class.javaPrimitiveType || params[1] == Boolean::class.javaObjectType)
                val matchesBoolPreset = params.size == 2 &&
                    (params[0] == Boolean::class.javaPrimitiveType || params[0] == Boolean::class.javaObjectType) &&
                    params[1] == CistaThemePreset::class.java

                if (!matchesPresetBool && !matchesBoolPreset) continue
                method.isAccessible = true

                for (preset in CistaThemePreset.entries) {
                    for (darkTheme in listOf(false, true)) {
                        val invoked = runCatching {
                            if (matchesPresetBool) {
                                method.invoke(target, preset, darkTheme)
                            } else {
                                method.invoke(target, darkTheme, preset)
                            }
                        }.getOrNull() as? ColorScheme ?: continue
                        val modeLabel = if (darkTheme) "Dark" else "Light"
                        results.add(NamedColorScheme("${preset.name}_$modeLabel", invoked))
                    }
                }
                if (results.isNotEmpty()) return results
            }
        }
        return results
    }

    /**
     * Stage B: enumerates every static `ColorScheme` field compiled into `ColorKt` / `ThemeKt`.
     */
    fun discoverStaticColorSchemes(): List<NamedColorScheme> {
        val seen = linkedMapOf<String, ColorScheme>()
        for (clazz in loadAvailableThemeClasses()) {
            for (field in clazz.declaredFields) {
                if (!Modifier.isStatic(field.modifiers)) continue
                if (field.type != ColorScheme::class.java) continue
                field.isAccessible = true
                val scheme = runCatching { field.get(null) as? ColorScheme }.getOrNull() ?: continue
                seen["${clazz.simpleName}.${field.name}"] = scheme
            }
        }
        return seen.map { (name, scheme) -> NamedColorScheme(name, scheme) }
    }

    /**
     * Combines Stage A (resolved presets) and Stage B (static scheme fields), preserving distinct
     * labeled entries for comprehensive WCAG validation.
     */
    fun discoverAllColorSchemes(): List<NamedColorScheme> {
        val resolved = discoverResolvedPresetSchemes()
        val staticSchemes = discoverStaticColorSchemes()
        return if (resolved.isNotEmpty()) {
            val existingNames = resolved.map { it.name }.toSet()
            resolved + staticSchemes.filter { it.name !in existingNames }
        } else {
            staticSchemes
        }
    }

    fun findOledDarkScheme(): NamedColorScheme? {
        val resolved = discoverResolvedPresetSchemes()
        resolved.firstOrNull { it.name == "OLED_NIGHT_Dark" }?.let { return it }

        val staticSchemes = discoverStaticColorSchemes()
        staticSchemes.firstOrNull {
            it.name.contains("oled", ignoreCase = true) && it.scheme.background.argbLong() == 0xFF000000L
        }?.let { return it }

        return staticSchemes.firstOrNull { it.name.contains("oled", ignoreCase = true) }
    }

    /**
     * Reads default values from `ProvidableCompositionLocal` instances (`LocalCistaExtendedColors`,
     * `LocalReducedMotion`) purely on JVM by invoking Compose's internal default value factory.
     */
    fun readCompositionLocalDefault(local: Any): Any? {
        var clazz: Class<*>? = local.javaClass
        while (clazz != null && clazz != Any::class.java) {
            for (field in clazz.declaredFields) {
                field.isAccessible = true
                val value = runCatching { field.get(local) }.getOrNull() ?: continue
                val extracted = unwrapValueHolder(value)
                if (extracted != null) return extracted
            }
            clazz = clazz.superclass
        }
        return null
    }

    private fun unwrapValueHolder(holder: Any): Any? {
        if (holder is Function0<*>) {
            return runCatching { holder.invoke() }.getOrNull()
        }
        if (holder is Lazy<*>) {
            return runCatching { holder.value }.getOrNull()
        }
        val holderClass = holder.javaClass
        if (holderClass.name.startsWith("java.") || holderClass.name.startsWith("javax.")) {
            return null
        }
        val currentGetter = holderClass.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                (it.name == "getCurrent" || it.name == "getValue") &&
                it.parameterCount == 0
        }
        if (currentGetter != null) {
            runCatching { currentGetter.isAccessible = true }
            val v = runCatching { currentGetter.invoke(holder) }.getOrNull()
            if (v != null) return v
        }
        for (f in holderClass.declaredFields) {
            if (Modifier.isStatic(f.modifiers)) continue
            if (runCatching { f.isAccessible = true }.isFailure) continue
            val nested = runCatching { f.get(holder) }.getOrNull() ?: continue
            if (nested is Lazy<*>) return runCatching { nested.value }.getOrNull()
            if (nested is Function0<*>) return runCatching { nested.invoke() }.getOrNull()
        }
        return null
    }

    fun readReducedMotionDefault(): Boolean? {
        return readCompositionLocalDefault(LocalReducedMotion) as? Boolean
    }

    /**
     * Discovers all `CistaExtendedColors` instances: the default exposed by
     * `LocalCistaExtendedColors` plus every static field of the same type in `ColorKt`/`ThemeKt`.
     */
    fun discoverExtendedColors(): List<ExtendedColorPaletteSnapshot> {
        val instances = linkedMapOf<String, Any>()
        val defaultInstance = readCompositionLocalDefault(LocalCistaExtendedColors)
        val expectedType = defaultInstance?.javaClass

        if (defaultInstance != null) {
            instances["LocalCistaExtendedColors.default"] = defaultInstance
        }

        for (clazz in loadAvailableThemeClasses()) {
            for (field in clazz.declaredFields) {
                if (!Modifier.isStatic(field.modifiers)) continue
                val matchesType = if (expectedType != null) {
                    expectedType.isAssignableFrom(field.type)
                } else {
                    field.type.simpleName.contains("ExtendedColors", ignoreCase = true)
                }
                if (!matchesType) continue
                field.isAccessible = true
                val instance = runCatching { field.get(null) }.getOrNull() ?: continue
                instances["${clazz.simpleName}.${field.name}"] = instance
            }
        }

        return instances.map { (name, obj) ->
            ExtendedColorPaletteSnapshot(
                sourceName = name,
                colorTokens = extractInlineColorTokens(obj)
            )
        }
    }

    /**
     * Extracts all Kotlin `androidx.compose.ui.graphics.Color` fields/properties from an extended
     * colors object, converting inline `ULong` raw bit patterns via `Color(rawLong.toULong()).argbLong()`.
     */
    fun extractInlineColorTokens(instance: Any): Map<String, Long> {
        val tokens = linkedMapOf<String, Long>()
        val clazz = instance.javaClass

        for (field in clazz.declaredFields) {
            if (Modifier.isStatic(field.modifiers)) continue
            field.isAccessible = true
            when (field.type) {
                Long::class.javaPrimitiveType, Long::class.javaObjectType -> {
                    val raw = runCatching { field.getLong(instance) }.getOrNull() ?: continue
                    tokens[field.name] = Color(raw.toULong()).argbLong()
                }
                Color::class.java -> {
                    val color = runCatching { field.get(instance) as? Color }.getOrNull() ?: continue
                    tokens[field.name] = color.argbLong()
                }
            }
        }

        // Also inspect mangled getters (`getDateMilestoneFg-0d7_KjU()`) in case properties are computed
        for (method in clazz.declaredMethods) {
            if (Modifier.isStatic(method.modifiers) || method.parameterCount != 0) continue
            if (!method.name.startsWith("get")) continue
            val isColorReturn = method.returnType == Long::class.javaPrimitiveType ||
                method.returnType == Color::class.java
            if (!isColorReturn) continue
            val propName = method.name
                .removePrefix("get")
                .substringBefore('-')
                .replaceFirstChar { it.lowercaseChar() }
            if (propName.isBlank() || propName in tokens) continue
            method.isAccessible = true
            val result = runCatching { method.invoke(instance) }.getOrNull() ?: continue
            when (result) {
                is Long -> tokens[propName] = Color(result.toULong()).argbLong()
                is Color -> tokens[propName] = result.argbLong()
            }
        }
        return tokens
    }
}

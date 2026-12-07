package ca.saboor.larpdot.service

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object PrefsBatcher {
    private val activeEditor = ThreadLocal<SharedPreferences.Editor?>()

    fun write(prefs: SharedPreferences, block: SharedPreferences.Editor.() -> Unit) {
        val batched = activeEditor.get()
        if (batched != null) {
            batched.block()
        } else {
            prefs.edit(action = block)
        }
    }

    fun <R> runBatch(prefs: SharedPreferences, block: () -> R): R {
        if (activeEditor.get() != null) return block()
        val editor = prefs.edit()
        activeEditor.set(editor)
        return try {
            val result = block()
            editor.apply()
            result
        } finally {
            activeEditor.remove()
        }
    }
}

internal open class PrefState<T>(
    default: T,
    private val read: (SharedPreferences) -> T,
    private val write: (SharedPreferences.Editor, T) -> Unit,
    private val normalize: (T) -> T = { it },
) {
    private val _flow = MutableStateFlow(default)
    val flow: StateFlow<T> = _flow.asStateFlow()
    private var initialized = false

    fun reload(prefs: SharedPreferences): T {
        val value = normalize(read(prefs))
        _flow.value = value
        initialized = true
        return value
    }

    fun get(prefs: SharedPreferences): T = if (!initialized) reload(prefs) else _flow.value

    fun set(prefs: SharedPreferences, value: T) {
        val clean = normalize(value)
        PrefsBatcher.write(prefs) { write(this, clean) }
        _flow.value = clean
        initialized = true
    }
}

internal class BooleanPref(
    key: String,
    default: Boolean,
) : PrefState<Boolean>(
    default = default,
    read = { it.getBoolean(key, default) },
    write = { editor, value -> editor.putBoolean(key, value) },
)

internal class FloatPref(
    key: String,
    default: Float,
    min: Float = -Float.MAX_VALUE,
    max: Float = Float.MAX_VALUE,
) : PrefState<Float>(
    default = default,
    read = { it.getFloat(key, default) },
    write = { editor, value -> editor.putFloat(key, value) },
    normalize = { raw -> if (raw.isFinite()) raw.coerceIn(min, max) else default.coerceIn(min, max) },
)

internal class IntPref(
    key: String,
    default: Int,
    min: Int = Int.MIN_VALUE,
    max: Int = Int.MAX_VALUE,
) : PrefState<Int>(
    default = default,
    read = { it.getInt(key, default) },
    write = { editor, value -> editor.putInt(key, value) },
    normalize = { it.coerceIn(min, max) },
)

internal class EnumPref<T : Enum<T>>(
    key: String,
    default: T,
    parse: (String?) -> T,
    serialize: (T) -> String = { it.name },
) : PrefState<T>(
    default = default,
    read = { parse(it.getString(key, null)) },
    write = { editor, value -> editor.putString(key, serialize(value)) },
)

internal inline fun <reified T : Enum<T>> enumByNamePref(key: String, default: T): EnumPref<T> = EnumPref(
    key = key,
    default = default,
    parse = { saved -> enumValues<T>().firstOrNull { it.name == saved } ?: default },
)

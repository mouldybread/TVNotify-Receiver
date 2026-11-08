package io.github.mouldybread.tvnotify

import java.io.File

internal object MultipartLookup {
    fun bytes(files: Map<String, String>, parameters: Map<String, List<String>>, key: String): ByteArray? {
        val aliases = files.keys.filter { it == key || (it.startsWith(key) && it.removePrefix(key).matches(Regex("[0-9]+"))) }
        val selected = when {
            files.containsKey(key) -> key
            key != "filename" && key != "filename2" -> aliases.singleOrNull { parameters[it]?.firstOrNull() == key } ?: aliases.singleOrNull()
            else -> aliases.singleOrNull()
        } ?: return null
        val path = files[selected] ?: return null
        return if (path.isEmpty()) byteArrayOf() else File(path).readBytes()
    }
}

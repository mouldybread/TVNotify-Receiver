package io.github.mouldybread.tvnotify

import java.io.File

internal object MultipartLookup {
    private val textFields = setOf("msg", "title", "duration", "fontsize", "position", "bkgcolor", "transparency", "interrupt")

    private fun resolve(keys: Set<String>, key: String): String? {
        if (key in keys) return key
        val aliases = keys.filter { candidate ->
            candidate.startsWith(key) && candidate.removePrefix(key).matches(Regex("[0-9]+"))
        }
        require(aliases.size <= 1) { "Ambiguous multipart field: $key" }
        return aliases.singleOrNull()
    }

    fun bytes(files: Map<String, String>, parameters: Map<String, List<String>>, key: String): ByteArray? {
        require(key in textFields || key == "filename" || key == "filename2") { "Unknown multipart field" }
        val fileKey = resolve(files.keys, key)
        if (fileKey != null) {
            val path = files.getValue(fileKey)
            return if (path.isEmpty()) byteArrayOf() else File(path).readBytes()
        }
        // Upload parameters hold filenames, not attachment bytes. Never decode them as images.
        if (key !in textFields) return null
        val parameterKey = resolve(parameters.keys, key) ?: return null
        val values = parameters.getValue(parameterKey)
        require(values.size == 1) { "Expected one value for multipart field: $key" }
        return values.single().toByteArray(Charsets.UTF_8)
    }
}

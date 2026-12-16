package com.tpn.tvnotify

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MultipartLookupTest {
    private fun tempFile(content: String): File =
        File.createTempFile("tvnotify", ".part").apply { writeText(content); deleteOnExit() }

    @Test
    fun fileBackedFieldIsReadFromItsTemporaryFile() {
        val file = tempFile("hello")
        val result = MultipartLookup.bytes(mapOf("msg" to file.path), emptyMap(), "msg")
        assertArrayEquals("hello".toByteArray(), result)
    }

    @Test
    fun emptyTemporaryFilePathGivesEmptyBytes() {
        val result = MultipartLookup.bytes(mapOf("filename" to ""), emptyMap(), "filename")
        assertArrayEquals(byteArrayOf(), result)
    }

    @Test
    fun textFieldFallsBackToTheParameterValue() {
        val result = MultipartLookup.bytes(emptyMap(), mapOf("title" to listOf("Door")), "title")
        assertArrayEquals("Door".toByteArray(), result)
    }

    @Test
    fun numberedAliasResolvesToTheField() {
        val file = tempFile("hi")
        val result = MultipartLookup.bytes(mapOf("msg1" to file.path), emptyMap(), "msg")
        assertArrayEquals("hi".toByteArray(), result)
    }

    @Test
    fun ambiguousAliasesAreRejected() {
        val files = mapOf("msg1" to "a", "msg2" to "b")
        assertThrows(IllegalArgumentException::class.java) {
            MultipartLookup.bytes(files, emptyMap(), "msg")
        }
    }

    @Test
    fun uploadFilenameParametersAreNeverDecodedAsImages() {
        val result = MultipartLookup.bytes(emptyMap(), mapOf("filename" to listOf("icon.png")), "filename")
        assertNull(result)
    }

    @Test
    fun missingFieldGivesNull() {
        assertNull(MultipartLookup.bytes(emptyMap(), emptyMap(), "msg"))
    }

    @Test
    fun unknownFieldIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            MultipartLookup.bytes(emptyMap(), emptyMap(), "other")
        }
    }

    @Test
    fun repeatedTextParameterIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            MultipartLookup.bytes(emptyMap(), mapOf("msg" to listOf("a", "b")), "msg")
        }
    }
}

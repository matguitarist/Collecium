package io.github.matguitarist.collecium.catalog

import java.io.File
import java.io.IOException

/** The catalog's file, replaced only by a whole new one: a build that stops or fails leaves the one before. */
class CatalogFile(val file: File) {
    val partial = File(file.parentFile, "${file.name}.partial")

    fun <T> replace(build: (File) -> T): T {
        clean()
        file.parentFile?.mkdirs()
        try {
            val result = build(partial)
            if (!partial.renameTo(file)) throw IOException("Can't replace $file")
            return result
        } finally {
            clean()
        }
    }

    private fun clean() {
        partial.delete()
        File("${partial.path}-journal").delete()
    }
}

package com.materialchat.ui.whatsnew

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The notes of one app version, as written in `assets/whats_new.md`. */
data class WhatsNewRelease(
    val version: String,
    val date: String,
    val sections: List<WhatsNewSection>
)

/** One group of notes: "New", "Improved" or "Fixed". */
data class WhatsNewSection(val title: String, val items: List<String>)

/**
 * Reads and picks the notes for the "What's new" sheet. The release workflow adds the notes of
 * each version to the file (`scripts/add-whats-new.py`) and stops when there are none.
 */
object WhatsNew {
    const val ASSET = "whats_new.md"

    suspend fun load(context: Context): List<WhatsNewRelease> = withContext(Dispatchers.IO) {
        parse(context.assets.open(ASSET).bufferedReader().use { it.readText() })
    }

    /** Newest first, in the order of the file. */
    fun parse(text: String): List<WhatsNewRelease> {
        val releases = mutableListOf<WhatsNewRelease>()
        text.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            val current = releases.lastOrNull()
            when {
                line.startsWith("## ") -> releases += WhatsNewRelease(
                    version = line.removePrefix("## ").substringBefore('|').trim(),
                    date = line.substringAfter('|', "").trim(),
                    sections = emptyList()
                )
                current == null -> Unit
                line.startsWith("- ") -> current.sections.lastOrNull()?.let { section ->
                    val grown = section.copy(items = section.items + line.removePrefix("- "))
                    releases[releases.lastIndex] =
                        current.copy(sections = current.sections.dropLast(1) + grown)
                }
                else -> releases[releases.lastIndex] =
                    current.copy(sections = current.sections + WhatsNewSection(line, emptyList()))
            }
        }
        return releases
    }

    /**
     * What to show after an update: every version since [seenVersion], or only the newest when
     * nothing was recorded yet (an update from a version without this sheet).
     */
    fun unseen(
        releases: List<WhatsNewRelease>,
        seenVersion: String?,
        currentVersion: String
    ): List<WhatsNewRelease> {
        val installed = releases.filter { compareVersions(it.version, currentVersion) <= 0 }
        return if (seenVersion == null) {
            installed.take(1)
        } else {
            installed.filter { compareVersions(it.version, seenVersion) > 0 }
        }
    }

    private fun compareVersions(first: String, second: String): Int {
        val a = first.split('.').map { it.toIntOrNull() ?: 0 }
        val b = second.split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(index) { 0 }.compareTo(b.getOrElse(index) { 0 })
            if (difference != 0) return difference
        }
        return 0
    }
}

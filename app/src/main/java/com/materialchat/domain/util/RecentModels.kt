package com.materialchat.domain.util

/** A model list in two parts: the models already used, last used first, and the rest in the order they came. */
data class RecentModels<T>(val recent: List<T>, val others: List<T>)

/**
 * Splits a model list by [usedModelNames], the names of the models that answered last, newest
 * first. The same model goes by different names at different providers, so names are compared with
 * [ModelIdentity]. When one list holds a model twice, the name that was really used comes first.
 */
fun <T> List<T>.splitByRecentUse(usedModelNames: List<String>, id: (T) -> String): RecentModels<T> {
    val rankByModel = HashMap<String, Int>()
    usedModelNames.forEachIndexed { rank, name ->
        ModelIdentity.canonicalKey(name)?.let { rankByModel.putIfAbsent(it, rank) }
    }
    if (rankByModel.isEmpty()) return RecentModels(emptyList(), this)
    val usedNames = usedModelNames.toSet()
    fun rank(item: T): Int? = ModelIdentity.canonicalKey(id(item))?.let(rankByModel::get)
    val (used, unused) = partition { rank(it) != null }
    return RecentModels(
        recent = used.sortedWith(compareBy({ rank(it) }, { id(it) !in usedNames })),
        others = unused
    )
}

/** The whole list with the last used models first; see [splitByRecentUse]. */
fun <T> List<T>.recentlyUsedFirst(usedModelNames: List<String>, id: (T) -> String): List<T> =
    splitByRecentUse(usedModelNames, id).let { it.recent + it.others }

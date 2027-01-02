package com.javiersc.penpot.gradle.plugin.internal

/**
 * Does the same with several things, as the files of a design, one after another or at the same
 * time. What it gives and how it fails never depend on which one ends first.
 */
internal interface PenpotWork {

    /**
     * What [action] gives for each one of [items], in their order, with at most [atOnce] at the
     * same time.
     */
    fun <T, R> each(items: List<T>, atOnce: Int = Int.MAX_VALUE, action: (T) -> R): List<R>

    /** One after another. */
    object InOrder : PenpotWork {

        override fun <T, R> each(items: List<T>, atOnce: Int, action: (T) -> R): List<R> {
            val outcomes: MutableList<Result<R>> = mutableListOf()
            for (item: T in items) {
                val outcome: Result<R> = runCatching { action(item) }
                outcomes += outcome
                // The design is checked whole, and after any other failure nothing else would work
                val failure: Throwable = outcome.exceptionOrNull() ?: continue
                if (failure !is PenpotGenerationException) break
            }
            return outcomes.values()
        }
    }
}

/**
 * The values of all of them, in order. The faults of the design that some of them found are told
 * together, and any other failure is the one of the first that has it.
 */
internal fun <R> List<Result<R>>.values(): List<R> {
    val failures: List<Throwable> = mapNotNull { it.exceptionOrNull() }
    failures.firstOrNull { it !is PenpotGenerationException }?.let { throw it }
    val faults: List<PenpotGenerationException> =
        failures.filterIsInstance<PenpotGenerationException>()
    if (faults.size == 1) throw faults.single()
    if (faults.isNotEmpty()) {
        throw PenpotGenerationException(faults.flatMap { it.messages }.distinct())
    }
    return map { it.getOrThrow() }
}

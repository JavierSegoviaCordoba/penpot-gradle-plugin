package com.javiersc.penpot.gradle.plugin.internal

/** What the board that is drawing takes from its caller before one of its layers. */
internal class ScreenDrawnState(private val writer: PenpotScreenWriter) {
    private val first: Int = writer.problems.size
    private val leavesBefore: Map<String, ScreenLeaf> = LinkedHashMap(writer.leaves)
    private val importsBefore: Set<String> = writer.imports.toSet()
    private val filesBefore: Set<PenpotSharedFile> = writer.sharedFiles.toSet()
    private val helpersBefore: Set<PenpotScreenHelper> = writer.helpers.toSet()
    private val movedFocusBefore: Boolean = writer.usesFocusManager
    private val usedYearBefore: Boolean = writer.usesYear
    private val typesBefore: Set<String> = writer.typeParameters.toSet()
    private val samplesBefore: Map<String, String?> = LinkedHashMap(writer.variantSamples)
    private val linksBefore: Map<String, PenpotClickLink> = LinkedHashMap(writer.variantLinks)
    private val clicksBefore: Set<String> = LinkedHashSet(writer.variantClicks)
    private val itemLinksBefore: Map<String, List<PenpotClickLink>> =
        LinkedHashMap(writer.variantItemLinks)
    private val marksBefore: Map<String, PenpotClickAnswer?> = LinkedHashMap(writer.variantAnswers)
    private val itemsBefore: Set<PenpotItemClick> = LinkedHashSet(writer.variantItems)
    private val submitButtonsBefore: Int = writer.submitButtons.size
    private val submitFieldsBefore: Int = writer.submitFields.size
    private val startFocusBefore: Int = writer.startFocus.size

    /** If the layer has a problem of its own, and not only of the boxes in it. */
    fun hasFaults(): Boolean = (first until writer.problems.size).any { it !in writer.boxed }

    /** Forgets what the layer takes: a box takes its place, whatever is wrong in it. */
    fun restore() {
        writer.boxed += first until writer.problems.size
        writer.leaves.clear()
        writer.leaves.putAll(leavesBefore)
        writer.imports.retainAll(importsBefore)
        writer.sharedFiles.retainAll(filesBefore)
        writer.helpers.retainAll(helpersBefore)
        writer.usesFocusManager = movedFocusBefore
        writer.usesYear = usedYearBefore
        writer.typeParameters.retainAll(typesBefore)
        writer.variantSamples.clear()
        writer.variantSamples.putAll(samplesBefore)
        writer.variantLinks.clear()
        writer.variantLinks.putAll(linksBefore)
        writer.variantClicks.clear()
        writer.variantClicks.addAll(clicksBefore)
        writer.variantItemLinks.clear()
        writer.variantItemLinks.putAll(itemLinksBefore)
        writer.variantAnswers.clear()
        writer.variantAnswers.putAll(marksBefore)
        writer.variantItems.clear()
        writer.variantItems.addAll(itemsBefore)
        // A button in the box is still the one that Enter clicks, which does nothing
        val buttons: List<ScreenSubmitButton> = writer.submitButtons.drop(submitButtonsBefore)
        writer.submitButtons.dropLast(buttons.size, buttons.map(ScreenSubmitButton::inBox))
        writer.submitFields.dropLast(writer.submitFields.size - submitFieldsBefore)
        writer.startFocus.dropLast(writer.startFocus.size - startFocusBefore)
    }

    private fun <T> MutableList<T>.dropLast(count: Int, others: List<T> = emptyList()) {
        subList(size - count, size).clear()
        addAll(others)
    }
}

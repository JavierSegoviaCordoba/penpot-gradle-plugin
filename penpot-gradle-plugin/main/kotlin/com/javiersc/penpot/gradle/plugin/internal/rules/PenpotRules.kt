package com.javiersc.penpot.gradle.plugin.internal.rules

/** The rules that the generators run: the ones of every set, in the order of [sets]. */
internal object PenpotRules {

    private val sets: List<PenpotRuleSet> = listOf(PenpotBuiltInRules())

    val patterns = sets.flatMap { it.patterns }
    val components = sets.flatMap { it.components }
    val skippedComponents = sets.flatMap { it.skippedComponents }
    val values = sets.flatMap { it.values }
    val drawnComponents = sets.flatMap { it.drawnComponents }
    val variants = sets.flatMap { it.variants }
    val clickBoxes = sets.flatMap { it.clickBoxes }
    val results = sets.flatMap { it.results }
    val drawings = sets.flatMap { it.drawings }
    val icons = sets.flatMap { it.icons }
    val drawingNames = sets.flatMap { it.drawingNames }
    val tokens = sets.flatMap { it.tokens }
    val boardFiles = sets.flatMap { it.boardFiles }
    val notices = sets.flatMap { it.notices }
    val screenBoards = sets.flatMap { it.screenBoards }
    val screenFacts = sets.flatMap { it.screenFacts }
    val boards = sets.flatMap { it.boards }
    val wrongLinks = sets.flatMap { it.wrongLinks }
    val lostLinks = sets.flatMap { it.lostLinks }
    val links = sets.flatMap { it.links }
    val copyChanges = sets.flatMap { it.copyChanges }
    val clickAnswers = sets.flatMap { it.clickAnswers }
    val clickWarnings = sets.flatMap { it.clickWarnings }
    val clicks = sets.flatMap { it.clicks }
    val missingScreens = sets.flatMap { it.missingScreens }
    val itemClicks = sets.flatMap { it.itemClicks }
    val navigation = sets.flatMap { it.navigation }
    val loosePieces = sets.flatMap { it.loosePieces }
}

package com.javiersc.penpot.gradle.plugin.internal

import kotlinx.serialization.json.JsonObject

/**
 * The boards that are the sample of a state of a component, not a screen of the app: nothing opens
 * them and their clicks go nowhere, so nothing of the navigation is a fault in them.
 */
internal class PenpotSampleBoards(screens: List<JsonObject>) {

    private val names: Set<String> =
        screens
            .filter { it.child("root")?.flag(PenpotTestStates.StateKey) == true }
            .mapNotNull { it.string("screen")?.substringBefore(" [") }
            .toSet()

    fun excuses(violation: PenpotScreenViolation): Boolean =
        violation.rule == PenpotScreenRule.Navigation &&
            violation.screen.substringBefore(" [") in names
}

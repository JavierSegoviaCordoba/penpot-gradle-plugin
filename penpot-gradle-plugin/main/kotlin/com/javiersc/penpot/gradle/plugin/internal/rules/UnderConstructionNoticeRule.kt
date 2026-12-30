package com.javiersc.penpot.gradle.plugin.internal.rules

import com.javiersc.penpot.gradle.plugin.internal.PenpotClickable
import com.javiersc.penpot.gradle.plugin.internal.PenpotComponentApi
import com.javiersc.penpot.gradle.plugin.internal.PenpotMarks
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenRule
import com.javiersc.penpot.gradle.plugin.internal.PenpotScreenViolation
import com.javiersc.penpot.gradle.plugin.internal.PenpotUnderConstruction
import com.javiersc.penpot.gradle.plugin.internal.child
import com.javiersc.penpot.gradle.plugin.internal.findLayer
import com.javiersc.penpot.gradle.plugin.internal.hasClick
import com.javiersc.penpot.gradle.plugin.internal.objects
import com.javiersc.penpot.gradle.plugin.internal.said
import com.javiersc.penpot.gradle.plugin.internal.string
import kotlinx.serialization.json.JsonObject

/**
 * The notice of the screens under construction can be drawn: the only component marked with
 * `@under-construction`, with a list of buttons, `destinations[]`. What is wrong is said once and
 * not in each screen.
 */
internal object UnderConstructionNoticeRule :
    PenpotRule<PenpotNoticeSubject, PenpotScreenViolation> {

    override val id: String = "under-construction-notice"

    override fun check(subject: PenpotNoticeSubject): List<PenpotScreenViolation> {
        val notices: List<String> = subject.notices
        val mark: String = PenpotMarks.said(PenpotMarks.UnderConstruction)
        val list: String = PenpotUnderConstruction.DestinationsList
        val button: String = PenpotMarks.said(PenpotMarks.Clickable, PenpotClickable.Button.value)
        fun wrong(message: String, cause: String? = null): List<PenpotScreenViolation> =
            listOf(
                PenpotScreenViolation(
                    PenpotScreenViolation.Everywhere,
                    PenpotScreenRule.Marks,
                    message,
                    cause = cause,
                )
            )
        val notice: String =
            when {
                notices.size > 1 ->
                    return wrong(
                        "${notices.joinToString(" and ") { "`$it`" }} are the notice, and " +
                            "the notice of the screens under construction is one component: keep " +
                            "one"
                    )
                !subject.isUsed -> return emptyList()
                else ->
                    notices.singleOrNull()
                        ?: return wrong(
                            "there are screens with `$mark`, and no component is their " +
                                "notice: say `notice: underConstruction` in one, with " +
                                "the board `$list` for its buttons, and run " +
                                "`updatePenpotScreens` and `updatePenpotComponents`"
                        )
            }
        val api: PenpotComponentApi =
            subject.apis[notice]
                ?: return wrong(
                    "`$notice` is the notice of the screens under construction, and it isn't " +
                        "generated: fix its violations, or include it",
                    cause = notice.takeIf { it in subject.failed },
                )
        if (api.parameters.none { it.layer == list }) {
            return wrong(
                "`$notice` is the notice of the screens under construction, and it has no board " +
                    "`$list`: add it, with a copy of a component with `$button`, which is " +
                    "the button of each screen that they go to"
            )
        }
        val isClicked: Boolean =
            subject.mains[notice].orEmpty().all { main ->
                val item: JsonObject? =
                    findLayer(main, list)?.objects("children")?.firstOrNull {
                        it.child("copy") != null
                    }
                item == null ||
                    subject.apis[item.child("copy")?.string("component")]?.hasClick == true
            }
        if (!isClicked) {
            return wrong(
                "the copy in `$list` of `$notice` isn't clicked: make it a copy of a component " +
                    "with `$button`"
            )
        }
        return emptyList()
    }
}

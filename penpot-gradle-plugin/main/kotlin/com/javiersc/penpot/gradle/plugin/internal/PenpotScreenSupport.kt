package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotNoticeSubject
import com.javiersc.penpot.gradle.plugin.internal.rules.PenpotRules
import com.javiersc.penpot.gradle.plugin.internal.rules.check
import kotlinx.serialization.json.JsonObject

internal fun PenpotScreensGenerator.isUnderConstruction(screen: JsonObject): Boolean =
    PenpotUnderConstruction.isMarked(screen.strings("marks"))

/**
 * If the notice of the screens under construction can be drawn: what is wrong with it is said once,
 * and not in each screen.
 */
internal fun PenpotScreensGenerator.checkNotice(isUsed: Boolean): Boolean {
    val subject =
        PenpotNoticeSubject(
            notices = root.strings(PenpotUnderConstruction.NoticesKey),
            isUsed = isUsed,
            apis = apis,
            failed = failed,
            mains = mains,
        )
    val found: List<PenpotScreenViolation> = PenpotRules.notices.check(subject)
    violations += found
    return found.isEmpty()
}

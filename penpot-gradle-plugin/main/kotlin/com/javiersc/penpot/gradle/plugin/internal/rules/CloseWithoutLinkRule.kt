package com.javiersc.penpot.gradle.plugin.internal.rules

/** What looks like what closes an overlay has a link. */
internal object CloseWithoutLinkRule : PenpotRule<PenpotClickSubject, String> {

    override val id: String = "close-without-link"

    override fun check(subject: PenpotClickSubject): List<String> {
        if (!subject.isUnanswered || !subject.hasOverlays) return emptyList()
        if (!PenpotOverlayExits.isCloseName(subject.layers)) return emptyList()
        return listOf(
            "${subject.screen}: ${subject.where} looks like what closes the overlay, and it has " +
                "no link, so a click on it does nothing: give it the interaction `Close overlay` " +
                "in ${subject.widths(subject.clickWidths)}"
        )
    }
}

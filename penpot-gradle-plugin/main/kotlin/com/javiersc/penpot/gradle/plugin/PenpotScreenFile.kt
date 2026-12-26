package com.javiersc.penpot.gradle.plugin

import java.io.Serializable

/** A Penpot file with screens. */
public data class PenpotScreenFile(
    /** Its id, the one of its address in Penpot. */
    val id: String,
    /** The app that its screens are of, as `shop`, or null for a project with only one. */
    val app: String? = null,
    /** `wide` or `narrow`, the only width of its boards, or null if it has both. */
    val width: String? = null,
) : Serializable

package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotExtension
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.kotlin.dsl.property

/** An option that a [property] of Gradle sets for one build, or [default] without it. */
internal fun ObjectFactory.penpotFlag(
    property: Provider<String>,
    default: Boolean,
): Property<Boolean> =
    property<Boolean>().convention(property.map(String::toBoolean).orElse(default))

/** If the faults of the design fail the build: always, but in one that asks for boxes. */
internal fun ObjectFactory.penpotStrict(providers: ProviderFactory): Property<Boolean> =
    property<Boolean>()
        .convention(
            providers
                .gradleProperty(PenpotExtension.BoxesProperty)
                .map { !it.toBoolean() }
                .orElse(true)
        )

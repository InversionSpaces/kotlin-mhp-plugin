package org.jetbrains.kotlin.mhp.gradle

import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import javax.inject.Inject

open class MhpExtension @Inject constructor(objects: ObjectFactory) {
    val reportFile: RegularFileProperty = objects.fileProperty()
}

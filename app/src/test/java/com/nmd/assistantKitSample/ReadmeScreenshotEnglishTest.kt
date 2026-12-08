package com.nmd.assistantKitSample

import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The README pictures in English: the same scenes as [ReadmeScreenshotTest], with the app in
 * English. Written next to the German ones as `screenshot_*_en.png`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "en-w411dp-h923dp-420dpi")
class ReadmeScreenshotEnglishTest(scene: Scene) : ReadmeScreenshotTest(scene) {

    override val suffix: String = "_en"

    override val subject: String = "Dentist"

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun scenes(): List<Array<Any>> = Scene.entries.map { arrayOf(it) }
    }
}
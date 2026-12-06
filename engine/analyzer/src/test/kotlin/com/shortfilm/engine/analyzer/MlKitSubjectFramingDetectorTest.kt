package com.shortfilm.engine.analyzer

import com.google.common.truth.Truth.assertThat
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.NormalizedBoundingBox
import org.junit.Test

class MlKitSubjectFramingDetectorTest {

    @Test
    fun `scoreBoxAlignment rewards centered subject for close detail and thirds power point for rule of thirds`() {
        val centered = NormalizedBoundingBox(left = 0.40f, top = 0.40f, right = 0.60f, bottom = 0.60f)
        val offCorner = NormalizedBoundingBox(left = 0.86f, top = 0.86f, right = 0.98f, bottom = 0.98f)
        val thirdsBox = NormalizedBoundingBox(left = 0.25f, top = 0.25f, right = 0.41f, bottom = 0.41f)

        val centeredScore = MlKitSubjectFramingDetector.scoreBoxAlignment(centered, FramingGuide.CENTER_SUBJECT)
        val offScore = MlKitSubjectFramingDetector.scoreBoxAlignment(offCorner, FramingGuide.CENTER_SUBJECT)
        val thirdsScore = MlKitSubjectFramingDetector.scoreBoxAlignment(thirdsBox, FramingGuide.RULE_OF_THIRDS)

        assertThat(centeredScore).isGreaterThan(0.90f)
        assertThat(offScore).isLessThan(0.45f)
        assertThat(thirdsScore).isGreaterThan(0.90f)
    }
}

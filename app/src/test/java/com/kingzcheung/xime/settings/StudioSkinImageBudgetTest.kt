package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioSkinImageBudgetTest {

    @Test
    fun validatesSkinImageBoundsWithLongPixelBudget() {
        assertTrue(StudioSkinImageManager.isValidSkinImageBounds(1080, 720))
        assertTrue(StudioSkinImageManager.isValidSkinImageBounds(4096, 4096))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(0, 100))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(100, -1))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(4097, 100))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(50_000, 50_000))
        assertFalse(StudioSkinImageManager.isValidSkinImageBounds(Int.MAX_VALUE, 2))
    }

    @Test
    fun downsamplesOversizedImagesWhileKeepingNormalAssetsCrisp() {
        // Cropped normal background & key assets keep sample=1 (100% original resolution)
        assertEquals(
            1,
            StudioSkinImageManager.computeSampleSize(
                1080, 720,
                StudioSkinImageBucket.BACKGROUND.maxWidth, StudioSkinImageBucket.BACKGROUND.maxHeight,
            ),
        )
        assertEquals(
            1,
            StudioSkinImageManager.computeSampleSize(
                240, 280,
                StudioSkinImageBucket.KEY.maxWidth, StudioSkinImageBucket.KEY.maxHeight,
            ),
        )
        // 4096x4096 raw image is aggressively downsampled before pixel allocation
        val bgSample = StudioSkinImageManager.computeSampleSize(
            4096, 4096,
            StudioSkinImageBucket.BACKGROUND.maxWidth, StudioSkinImageBucket.BACKGROUND.maxHeight,
        )
        assertEquals(4, bgSample)
        assertTrue((4096 / bgSample) <= StudioSkinImageBucket.BACKGROUND.maxWidth)

        val keySample = StudioSkinImageManager.computeSampleSize(
            4096, 4096,
            StudioSkinImageBucket.KEY.maxWidth, StudioSkinImageBucket.KEY.maxHeight,
        )
        assertEquals(16, keySample)
        assertTrue((4096 / keySample) <= StudioSkinImageBucket.KEY.maxWidth)
    }

    @Test
    fun targetSizePreservesAspectRatioWithinBucket() {
        assertEquals(1080 to 720, StudioSkinImageManager.computeTargetSize(1080, 720, 1280, 1280))
        val (w, h) = StudioSkinImageManager.computeTargetSize(2000, 1000, 1280, 1280)
        assertEquals(1280, w)
        assertEquals(640, h)
    }
}

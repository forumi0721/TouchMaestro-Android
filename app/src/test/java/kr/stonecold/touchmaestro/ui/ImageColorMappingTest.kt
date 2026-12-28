package kr.stonecold.touchmaestro.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageColorMappingTest {
    @Test fun mapsFitImageAndRejectsLetterbox() {
        assertEquals(50 to 50, imagePixelAt(100f, 100f, 200, 200, 100, 100))
        assertEquals(50 to 25, imagePixelAt(100f, 100f, 200, 200, 100, 50))
        assertNull(imagePixelAt(100f, 49f, 200, 200, 100, 50))
        assertNull(imagePixelAt(200f, 100f, 200, 200, 100, 50))
    }
}

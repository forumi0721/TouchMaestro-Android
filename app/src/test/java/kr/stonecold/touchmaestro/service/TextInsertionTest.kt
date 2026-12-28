package kr.stonecold.touchmaestro.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextInsertionTest {
    @Test fun insertsUnicodeAndReplacesSelection() {
        assertEquals("앞 한글 문장 끝", insertTextAtSelection("앞 낡은 끝", 2, 4, "한글 문장"))
        assertEquals("안녕하세요!", insertTextAtSelection("", 0, 0, "안녕하세요!"))
    }
    @Test fun rejectsInvalidSelection() {
        assertNull(insertTextAtSelection("abc", -1, 0, "x"))
        assertNull(insertTextAtSelection("abc", 2, 1, "x"))
        assertNull(insertTextAtSelection("abc", 0, 4, "x"))
    }
}

package com.example

import com.example.data.network.SourceFailoverEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun extractYouTubeVideoId_handlesAllFormats() {
        assertEquals(
            "dQw4w9WgXcQ",
            SourceFailoverEngine.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            SourceFailoverEngine.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            SourceFailoverEngine.extractYouTubeVideoId("https://youtube.com/shorts/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            SourceFailoverEngine.extractYouTubeVideoId("dQw4w9WgXcQ")
        )
        assertNull(SourceFailoverEngine.extractYouTubeVideoId("بحث عادي"))
    }
}

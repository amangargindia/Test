package app.focusproject

import app.focusproject.notes.Attachments
import app.focusproject.notes.Markdown
import org.junit.Assert.assertEquals
import org.junit.Test

class MistakePicturesTest {
    @Test fun picturesSplitFromTextAndBack() {
        val details = "Lost the minus sign.\n\n![picture](att:a.jpg)\n\nOn line 3 too.\n![x](att:b.jpg)"
        val (text, pics) = Attachments.splitPictures(details)
        assertEquals("Lost the minus sign.\n\nOn line 3 too.", text)
        assertEquals(listOf("att:a.jpg", "att:b.jpg"), pics)
        val joined = Attachments.joinPictures(text, pics)
        assertEquals("Lost the minus sign.\n\nOn line 3 too.\n\n![picture](att:a.jpg)\n\n![picture](att:b.jpg)", joined)
        assertEquals(2, Markdown.parse(joined).count { it is Markdown.Image })
        assertEquals(Attachments.splitPictures(joined), text to pics)
    }

    @Test fun picturesOnlyOrTextOnly() {
        assertEquals("![picture](att:c.jpg)", Attachments.joinPictures("  ", listOf("att:c.jpg")))
        assertEquals("plain", Attachments.joinPictures("plain", emptyList()))
        // A web picture or an inline mention stays part of the text.
        assertEquals("see ![p](att:d.jpg) here" to emptyList<String>(), Attachments.splitPictures("see ![p](att:d.jpg) here"))
    }
}

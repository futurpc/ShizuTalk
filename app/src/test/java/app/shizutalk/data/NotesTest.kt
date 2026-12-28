package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NotesTest {
    @Test fun keepsLineBreaks() = assertEquals("first\nsecond\n\nthird", Notes.tidy("  first \n  second\r\n\n\n\nthird  "))

    @Test fun collapsesSpaces() = assertEquals("a b\nc", Notes.tidy("a \t  b\nc\n\n"))

    @Test fun joinsLinesForTheCallList() = assertEquals("a b c", Notes.oneLine("a\nb\n\nc"))
}

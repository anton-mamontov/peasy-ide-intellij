package io.github.antonmamontov.peasy.test

import org.junit.Assert.assertEquals
import org.junit.Test

class PTestLocatorTest {
    @Test
    fun `names a test by its project file and its name`() {
        assertEquals("p-test:///work/ClientServer.pproj::tcSingleClient", PTestLocator.url("/work/ClientServer.pproj", "tcSingleClient"))
    }

    @Test
    fun `names a test the same way whichever separator its path uses`() {
        assertEquals(PTestLocator.url("C:/work/ClientServer.pproj", "tc"), PTestLocator.url("C:\\work\\ClientServer.pproj", "tc"))
    }
}

package ir.alirezaoudi.yadkar

import ir.alirezaoudi.yadkar.data.AgentServer
import org.junit.Assert.*
import org.junit.Test

class AgentServerTest {
    private val default = "https://yadkar.alirezaoudi.ir"
    private val own = "https://sync.example.org:8443/Work"

    @Test fun newInstallHasNoVisibleAddress() {
        for (value in listOf(null, "", "  ")) {
            val server = AgentServer.stored(value)
            assertTrue(server.isDefault)
            assertEquals("", server.editorText)
            assertEquals(default, server.url)
        }
    }
    @Test fun storedDefaultVariantsNeverPopulateEditor() {
        for (s in listOf(default, " $default/ ", "HTTPS://YADKAR.ALIREZAOUDI.IR:443/")) {
            assertTrue(AgentServer.stored(s).isDefault)
            assertEquals("", AgentServer.stored(s).editorText)
        }
    }
    @Test fun storedCustomPreservesPathCaseAndPort() {
        val server = AgentServer.stored(" $own// ")
        assertFalse(server.isDefault)
        assertEquals(own, server.editorText)
        assertEquals(own, server.url)
    }
    @Test fun openingAnOldSettingDoesNotSilentlyRedirectIt() {
        val legacy = AgentServer.stored("legacy-host")
        assertEquals("legacy-host", legacy.editorText)
        assertNull(AgentServer.custom(legacy.editorText))
    }
    @Test fun resetRestoresPromptEndpointNotDisplayName() {
        val reset = AgentServer.custom(own)!!.reset()
        assertTrue(reset.isDefault)
        assertEquals("", reset.editorText)
        assertEquals(default, reset.url)
    }
    @Test fun validHttpBases() {
        for (s in listOf(own, "http://127.0.0.1:8787", "http://localhost", "https://[::1]:443", "https://example.org/path")) {
            assertEquals(s, AgentServer.custom(" $s/ ")?.url)
        }
        assertTrue(AgentServer.custom(default)!!.isDefault)
    }
    @Test fun rejectsNonBaseUrls() {
        for (s in listOf("", "ftp://x", "https://", "https:/bad", "abc", "http://x y", "https://x:",
            "https://x:0", "https://x:65536", "https://x:bad", "https://a@b", "https://x?a=b", "https://x#fragment")) {
            assertNull(s, AgentServer.custom(s))
        }
    }
}

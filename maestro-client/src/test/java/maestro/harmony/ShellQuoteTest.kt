package maestro.harmony

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS

/**
 * L1 pure-logic tests for [shellQuote] — the single authoritative single-quote
 * wrapper shared by [UiTestCli], [HarmonyDriver] and [HarmonyAppManager] for all
 * HarmonyOS `hdc shell` arguments.
 *
 * Two layers:
 *  - exact-output assertions lock the regression (and document the `'\''` technique);
 *  - a real `/bin/sh` round-trip proves the quoting is semantically correct, i.e. a
 *    POSIX shell parses the quoted token back into the original string verbatim.
 */
class ShellQuoteTest {

    // -------------------------------------------------------------------------
    // Exact-output assertions (regression lock + documented examples)
    // -------------------------------------------------------------------------

    @Test
    fun `empty string becomes a pair of single quotes`() {
        assertThat(shellQuote("")).isEqualTo("''")
    }

    @Test
    fun `plain string is wrapped in single quotes`() {
        assertThat(shellQuote("hello")).isEqualTo("'hello'")
    }

    @Test
    fun `string with spaces is wrapped intact`() {
        assertThat(shellQuote("hello world")).isEqualTo("'hello world'")
    }

    @Test
    fun `single apostrophe in the middle uses the close-escape-reopen technique`() {
        // it's → it + '\'' + s → wrap
        assertThat(shellQuote("it's")).isEqualTo("'it'\\''s'")
    }

    @Test
    fun `a string that is only a single quote`() {
        // ' → '\'' → wrap → ''\'''
        assertThat(shellQuote("'")).isEqualTo("''\\'''")
    }

    @Test
    fun `multiple apostrophes are each escaped`() {
        // a'b'c → a'\''b'\''c → wrap
        assertThat(shellQuote("a'b'c")).isEqualTo("'a'\\''b'\\''c'")
    }

    @Test
    fun `leading apostrophe`() {
        assertThat(shellQuote("'x")).isEqualTo("''\\''x'")
    }

    @Test
    fun `trailing apostrophe`() {
        assertThat(shellQuote("x'")).isEqualTo("'x'\\'''")
    }

    @Test
    fun `url with shell-special chars is left untouched inside the quotes`() {
        val url = "https://x.com/?a=1&b=2"
        assertThat(shellQuote(url)).isEqualTo("'https://x.com/?a=1&b=2'")
    }

    @Test
    fun `other shell metacharacters are not escaped inside single quotes`() {
        // ;, &, |, $, backtick, *, (), <>, double-quote, backslash all pass through
        val raw = "a;b&c|d \$e `f` *g* (h) <i> \"j\" \\k"
        assertThat(shellQuote(raw)).isEqualTo("'$raw'")
    }

    @Test
    fun `double quotes are preserved verbatim`() {
        assertThat(shellQuote("say \"hi\"")).isEqualTo("'say \"hi\"'")
    }

    // -------------------------------------------------------------------------
    // Semantic proof: round-trip through a real POSIX shell
    // -------------------------------------------------------------------------

    @EnabledOnOs(OS.MAC, OS.LINUX)
    @Test
    fun `quoted token round-trips back to the original through bin sh`() {
        val inputs = listOf(
            "",
            "hello",
            "hello world",
            "it's",
            "'",
            "a'b'c",
            "'x",
            "x'",
            "https://x.com/?a=1&b=2",
            "a;b&c|d \$e `f` *g* (h) <i> \"j\" \\k",
            "say \"hi\"",
            "  leading and trailing spaces  ",
        )
        for (input in inputs) {
            assertThat(shellRoundTrip(input)).isEqualTo(input)
        }
    }

    /**
     * Feed `printf %s <shellQuote(input)>` to a real shell and return exactly what
     * it printed. If [shellQuote] is correct the output equals [input] byte-for-byte.
     */
    private fun shellRoundTrip(input: String): String {
        val process = ProcessBuilder("/bin/sh", "-c", "printf %s ${shellQuote(input)}")
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.readBytes().toString(Charsets.UTF_8)
        process.waitFor()
        return out
    }
}

package dev.tabdesk.linux;
import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
@RunWith(org.robolectric.RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 34)
public class StampTest {
    private static boolean ok(String have, String want) { return LinuxService.covers(have, want); }
    @Test public void onlyMissingThingsCount() {
        String have = "9\nko_KR\nko\nclaude,browser,vscode,java";
        assertTrue(ok(have, have)); assertTrue(ok(have, "9\nko_KR\nko\nclaude,browser")); assertTrue(ok(have, "9\nko_KR\n\nclaude"));
        assertFalse(ok(have, "10\nko_KR\nko\nclaude")); assertFalse(ok(have, "9\nja_JP\nko\nclaude")); assertFalse(ok(have, "9\nko_KR\nko,ja\nclaude"));
        assertFalse(ok("9\nko_KR\nko\nclaude", "9\nko_KR\nko\nclaude,java"));
        for (String old : new String[]{"", "2", "8", "9\nko_KR"}) assertFalse(ok(old, have));
    }
    @Test public void nothingChosen() { assertTrue(ok("9\nen_US\n\nclaude", "9\nen_US\n\nclaude")); }
}

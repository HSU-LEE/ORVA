package dev.tabdesk;
import static org.junit.Assert.*;
import dev.tabdesk.linux.ProotCommand;
import java.io.File;
import java.util.*;
import org.junit.Test;
public class ProotCommandTest {
    private final ProotCommand pc = new ProotCommand(new File("/lib"), new File("/data"));
    @Test public void guestEnvironmentIsScrubbed() {
        List<String> a = pc.argv(false, null, Arrays.asList("claude"));
        int env = a.indexOf("/usr/bin/env");
        assertEquals("-i", a.get(env + 1));
        for (String s : a) assertFalse(s, s.startsWith("ANDROID_"));
        for (String k : pc.env().keySet()) assertFalse(k, k.startsWith("ANDROID_"));
        assertEquals("claude", a.get(a.size() - 1));
    }
    @Test public void userAndStorage() {
        assertTrue(pc.argv(false, null, List.of()).contains("--change-id=1000:1000"));
        assertTrue(pc.argv(true, null, List.of()).contains("--change-id=0:0"));
        assertTrue(pc.argv(false, new File("/sd"), List.of()).contains("--bind=/sd:/home/dev/device"));
        assertFalse(String.join(" ", pc.argv(false, null, List.of())).contains("/home/dev/device"));
    }
}

package dev.tabdesk.linux;
import static org.junit.Assert.*;
import org.junit.Test;
public class ProgressTest {
    @Test public void movesForwardOnly() {
        Progress p = new Progress();
        assertTrue(Progress.is("dlstatus:3:50.0:Retrieving file 3 of 9")); assertFalse(Progress.is("Unpacking x"));
        assertTrue(p.take("dlstatus:3:50.0:Retrieving")); assertEquals(20, p.percent());
        assertTrue(p.take("pmstatus:libc6:arm64:50.0:Unpacking libc6:arm64")); assertEquals(70, p.percent());
        assertFalse(p.take("dlstatus:1:1.0:again")); assertEquals(70, p.percent());
        assertFalse(p.take("pmstatus:dpkg-exec:nonsense")); assertTrue(p.take("pmstatus:x:100:Done")); assertEquals(99, p.percent());
        p.next(); assertEquals(0, p.percent());
    }
}

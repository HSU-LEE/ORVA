package dev.tabdesk.linux;
import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
public class HomeFolderTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private File home;
    @Before public void user() throws Exception { home = tmp.newFolder("home"); new File(home, "dev").mkdir(); Files.write(new File(home, "dev/.bashrc").toPath(), new byte[1]); Files.write(new File(home, "dev/work").toPath(), new byte[]{7}); }
    private void check(String login) throws Exception {
        assertFalse(Files.isSymbolicLink(new File(home, login).toPath())); assertTrue(new File(home, login).isDirectory());
        assertArrayEquals(new byte[]{7}, Files.readAllBytes(new File(home, "dev/work").toPath()));
    }
    @Test public void renamesBackAndForth() throws Exception { for (String n : new String[]{"dev", "alex", "alex", "kim", "dev", "user"}) { Account.moveHome(home, n); check(n); }
        for (String old : new String[]{"dev", "alex", "kim"}) assertArrayEquals(old, new byte[]{7}, Files.readAllBytes(new File(home, old + "/work").toPath())); }
    /** Up to 2.0 the folder was /home/dev and the name a link to it. */
    @Test public void upgradesFromLink() throws Exception { Files.createSymbolicLink(new File(home, "alex").toPath(), Paths.get("dev")); Account.moveHome(home, "alex"); check("alex"); }
    @Test public void beforeTheUserExists() throws Exception { File e = tmp.newFolder("empty"); Account.moveHome(e, "alex"); assertEquals(0, e.list().length); }
}

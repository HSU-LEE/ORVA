package dev.tabdesk.linux;
import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
public class CatalogTest {
    @Rule public TemporaryFolder t = new TemporaryFolder();
    private void put(String p, String s) throws Exception { File f = new File(t.getRoot(), p); f.getParentFile().mkdirs(); Files.write(f.toPath(), s.getBytes("UTF-8")); }
    @Test public void findsProgramsAndFiles() throws Exception {
        put("usr/share/applications/a.desktop", "[Desktop Entry]\nType=Application\nName=Terminal\nName[ko]=터미널\nIcon=term\n[Desktop Action x]\nName=New\nNoDisplay=true\n");
        put("usr/share/applications/b.desktop", "[Desktop Entry]\nName=Junk\n"); put("home/kim/.local/share/applications/b.desktop", "[Desktop Entry]\nName=Junk\nNoDisplay=true\n");
        put("usr/share/pixmaps/term.png", "x");
        put("home/kim/projects/shop/main.py", ""); put("home/kim/projects/shop/node_modules/main.js", ""); put("home/kim/.ssh/main_key", ""); put("home/kim/domain.txt", "");
        Catalog c = new Catalog(t.getRoot(), "kim"); c.load(Locale.KOREA);
        List<Catalog.Entry> p = c.find("터미", true, 5); assertEquals(1, p.size()); assertEquals("터미널", p.get(0).name); assertEquals("/usr/share/applications/a.desktop", p.get(0).path); assertNotNull(p.get(0).icon);
        assertEquals("english name too", 1, c.find("a.desk", true, 5).size()); assertTrue(c.find("junk", true, 5).isEmpty());
        List<Catalog.Entry> f = c.find("main", false, 5); assertEquals(2, f.size()); assertEquals("main.py", f.get(0).name); assertEquals("/home/kim/projects/shop/main.py", f.get(0).path); assertEquals("~/projects/shop", f.get(0).about);
    }
}

package dev.tabdesk;
import static org.junit.Assert.*;
import java.io.File;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.*;
/** Every language has every text, with the same placeholders. */
public class TranslationsTest {
    private static Map<String, String> read(File f) throws Exception {
        Map<String, String> m = new TreeMap<>();
        NodeList l = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName("string");
        for (int i = 0; i < l.getLength(); i++) { Element e = (Element) l.item(i); if (!"false".equals(e.getAttribute("translatable"))) m.put(e.getAttribute("name"), e.getTextContent()); }
        return m;
    }
    @Test public void complete() throws Exception {
        File res = new File("src/main/res"); Map<String, String> en = read(new File(res, "values/strings.xml")); int langs = 0;
        for (File d : Objects.requireNonNull(res.listFiles())) {
            File f = new File(d, "strings.xml"); if (!d.getName().startsWith("values-") || !f.exists()) continue;
            Map<String, String> t = read(f); langs++;
            assertEquals(d.getName(), en.keySet(), t.keySet());
            for (String k : en.keySet()) { assertFalse(d + k, t.get(k).trim().isEmpty()); assertEquals(d + k, en.get(k).contains("%1$s"), t.get(k).contains("%1$s")); }
        }
        assertEquals(Prefs.LANGS.length - 2, langs);
    }
}

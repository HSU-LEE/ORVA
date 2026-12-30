package dev.tabdesk;
import static org.junit.Assert.*;
import dev.tabdesk.linux.TarExtractor;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.tukaani.xz.XZInputStream;
public class TarExtractorTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private final TarExtractor.Fs fs = new TarExtractor.Fs() {
        public void symlink(String t, File l) throws IOException { Files.createSymbolicLink(l.toPath(), Paths.get(t)); }
        public void chmod(File f, int m) throws IOException { Files.setAttribute(f.toPath(), "unix:mode", m); }
    };
    private static void sh(File dir, String c) throws Exception {
        assertEquals(c, 0, new ProcessBuilder("bash", "-c", c).directory(dir).inheritIO().start().waitFor());
    }
    /** The shipped archive must unpack to every name, type, size and link target that GNU tar lists. */
    @Test public void matchesArchiveListing() throws Exception {
        File xz = new File("src/tab/assets/rootfs.tar.xz");
        Assume.assumeTrue(xz.exists());
        File a = tmp.newFolder("a");
        try (InputStream in = new XZInputStream(new BufferedInputStream(new FileInputStream(xz)))) { assertTrue(new TarExtractor(in, a, fs).extract(null) > 3000); }
        sh(a, "tar --numeric-owner --quoting-style=literal -tvf " + xz.getAbsolutePath() + " | awk '{t=substr($1,1,1); s=(t==\"-\")?$3:0; $1=$2=$3=$4=$5=\"\"; sub(/^ +/,\"\"); sub(/\\/$/,\"\"); print t, s, $0}' | sort > ../want"
                + " && find . \\( -type l -printf 'l 0 %p -> %l\\n' \\) -o \\( -type d -printf 'd 0 %p\\n' \\) -o -printf '- %s %p\\n' | sort > ../got; diff ../want ../got | head -5; cmp ../want ../got");
        assertTrue(Files.isSymbolicLink(new File(a, "bin").toPath()));
        assertEquals(04755, (int) Files.getAttribute(new File(a, "usr/bin/sudo").toPath(), "unix:mode") & 07777);
    }
    @Test public void longNamesAndHardLinks() throws Exception {
        File s = tmp.newFolder("s"), o = tmp.newFolder("o");
        String n = "d".repeat(90) + "/" + "f".repeat(90);
        sh(s, "mkdir " + "d".repeat(90) + " && echo hi > " + n + " && ln " + n + " hard && ln -s " + n + " soft && tar --format=gnu -cf ../t.tar .");
        try (InputStream in = new FileInputStream(new File(tmp.getRoot(), "t.tar"))) { new TarExtractor(in, o, fs).extract(null); }
        for (String f : new String[]{n, "hard", "soft"}) assertEquals("hi\n", new String(Files.readAllBytes(new File(o, f).toPath())));
    }
    @Test(expected = IOException.class) public void rejectsEscapes() throws Exception {
        File s = tmp.newFolder("s"), o = tmp.newFolder("o");
        sh(s, "touch ../x && tar -P -cf ../t.tar ../x");
        try (InputStream in = new FileInputStream(new File(tmp.getRoot(), "t.tar"))) { new TarExtractor(in, o, fs).extract(null); }
    }
}

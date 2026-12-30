package dev.tabdesk;
import static org.junit.Assert.*;
import dev.tabdesk.linux.Account;
import org.junit.Test;
public class AccountTest {
    private static final String PW = "root:x:0:0:root:/root:/bin/bash\ndev:x:1000:1000::/home/dev:/bin/bash\n_apt:x:42:65534::/nonexistent:/usr/sbin/nologin\n";
    @Test public void suggestions() {
        assertEquals("alex", Account.suggest("Alex Kim")); assertEquals("jose", Account.suggest("José")); assertEquals("min-su", Account.suggest("Min-su Kim"));
        for (String s : new String[]{"민수", "", "  ", "123", "root", "田中", "::::"}) assertEquals(s, "user", Account.suggest(s));
    }
    @Test public void validity() {
        assertTrue(Account.valid("minsu_2")); for (String s : new String[]{"", "Minsu", "2min", "min su", "root", "a:b", "x\ny", "a".repeat(40)}) assertFalse(s, Account.valid(s));
    }
    @Test public void renamesOnlyTheUser() {
        String p = Account.passwd(PW, "minsu", "김민수: 개발,자\n");
        assertTrue(p, p.contains("minsu:x:1000:1000:김민수  개발 자,,,:/home/minsu:/bin/bash\n"));
        assertTrue(p.startsWith("root:x:0:0:root:/root:/bin/bash\n")); assertEquals(3, p.split("\n").length);
        assertEquals("dev", Account.current(PW)); assertEquals("minsu", Account.current(p));
        assertEquals("video:x:44:minsu,adm\nminsu:x:1000:\ndevs:x:9:\n", Account.rename("video:x:44:dev,adm\ndev:x:1000:\ndevs:x:9:\n", "dev", "minsu"));
    }
}

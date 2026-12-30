package dev.tabdesk;
import static org.junit.Assert.*;
import org.junit.Test;
public class ComposeDiffTest {
    private static void check(String a, String b, int bs, String ins) {
        ComposeDiff d = new ComposeDiff(a, b);
        assertEquals(bs, d.backspaces); assertEquals(ins, d.insert);
    }
    @Test public void hangulComposition() { check("", "ㅎ", 0, "ㅎ"); check("ㅎ", "하", 1, "하"); check("한", "하나", 1, "하나"); check("안녕", "안녕하", 0, "하"); }
    @Test public void deletion() { check("한글", "한", 1, ""); check("abc", "", 3, ""); }
    @Test public void emojiCountsOnce() { check("😀", "😁", 1, "😁"); check("a😀", "a", 1, ""); }
}

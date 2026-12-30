package dev.tabdesk;

import java.math.BigDecimal;
import java.math.MathContext;

/** Arithmetic for the search field: + - * / % ^ and brackets, also × ÷ and thousands commas. */
public final class Calc {
    private final String s;
    private int i;
    private Calc(String s) { this.s = s; }

    /** The result as text, or null if this is not a calculation. */
    public static String of(String in) {
        String t = in.replace('×', '*').replace('÷', '/').replace('−', '-').replaceAll("(?<=\\d),(?=\\d{3})", "").replaceAll("\\s+", "");
        if (t.endsWith("=")) t = t.substring(0, t.length() - 1);
        if (t.length() > 200 || !t.matches("[-+*/%^().\\d]+") || !t.matches(".*\\d.*") || !t.matches(".*[\\d)][-+*/%^].*")) return null;
        try {
            Calc c = new Calc(t);
            double v = c.sum();
            if (c.i != t.length() || Double.isNaN(v) || Double.isInfinite(v)) return null;
            return new BigDecimal(v).round(new MathContext(12)).stripTrailingZeros().toPlainString();
        } catch (IllegalArgumentException e) { return null; }
    }
    private boolean eat(char c) { if (i < s.length() && s.charAt(i) == c) { i++; return true; } return false; }
    private double sum() { double v = product(); while (true) { if (eat('+')) v += product(); else if (eat('-')) v -= product(); else return v; } }
    private double product() {
        double v = sign();
        while (true) {
            if (eat('*')) v *= sign();
            else if (eat('/')) v /= sign();
            else if (i < s.length() && s.charAt(i) == '%' && i + 1 < s.length() && (Character.isDigit(s.charAt(i + 1)) || s.charAt(i + 1) == '(')) { i++; v %= sign(); }
            else return v;
        }
    }
    private double sign() { if (eat('-')) return -sign(); if (eat('+')) return sign(); return power(); }
    private double power() { double v = atom(); return eat('^') ? Math.pow(v, sign()) : v; }
    private double atom() {
        double v;
        if (eat('(')) { v = sum(); if (!eat(')')) throw new IllegalArgumentException(); }
        else { int a = i; while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++; v = Double.parseDouble(s.substring(a, i)); }
        // A percent sign that no number follows means "hundredths".
        while (i < s.length() && s.charAt(i) == '%' && (i + 1 == s.length() || !(Character.isDigit(s.charAt(i + 1)) || s.charAt(i + 1) == '('))) { i++; v /= 100; }
        return v;
    }
}

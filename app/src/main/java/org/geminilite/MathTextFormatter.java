package org.geminilite;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.SubscriptSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight zero-dependency formatter that turns raw LaTeX ($...$, \frac, ^, _, \sqrt, symbols)
 * and basic Markdown (**bold**, `code`) into clean readable Unicode + Android Spans.
 */
public final class MathTextFormatter {

    private MathTextFormatter() {}

    public static CharSequence format(String raw) {
        if (raw == null || raw.isEmpty()) return "";

        String s = raw;

        // 1. Strip LaTeX math delimiters ($...$, $$...$$, \(...\), \[...\])
        s = s.replace("$$", "");
        s = s.replace("\\(", "").replace("\\)", "");
        s = s.replace("\\[", "").replace("\\]", "");
        // Remove single $ around math expressions, keeping literal currency like $50 intact
        s = s.replaceAll("\\$([^$\\n]+)\\$", "$1");

        // 2. Replace common LaTeX commands with clean Unicode symbols
        s = s.replace("\\cdot", "·")
             .replace("\\times", "×")
             .replace("\\div", "÷")
             .replace("\\pm", "±")
             .replace("\\mp", "∓")
             .replace("\\leq", "≤").replace("\\le", "≤")
             .replace("\\geq", "≥").replace("\\ge", "≥")
             .replace("\\neq", "≠").replace("\\ne", "≠")
             .replace("\\approx", "≈")
             .replace("\\equiv", "≡")
             .replace("\\infty", "∞")
             .replace("\\rightarrow", "→").replace("\\to", "→")
             .replace("\\leftarrow", "←")
             .replace("\\Rightarrow", "⇒")
             .replace("\\Leftrightarrow", "⇔")
             .replace("\\alpha", "α")
             .replace("\\beta", "β")
             .replace("\\gamma", "γ")
             .replace("\\delta", "δ")
             .replace("\\Delta", "Δ")
             .replace("\\epsilon", "ε")
             .replace("\\theta", "θ")
             .replace("\\lambda", "λ")
             .replace("\\mu", "μ")
             .replace("\\pi", "π")
             .replace("\\sigma", "σ")
             .replace("\\phi", "φ")
             .replace("\\omega", "ω")
             .replace("\\Omega", "Ω")
             .replace("\\sum", "∑")
             .replace("\\prod", "∏")
             .replace("\\int", "∫")
             .replace("\\partial", "∂")
             .replace("\\degree", "°")
             .replace("^\\circ", "°")
             .replace("\\circ", "°")
             .replace("\\quad", "  ")
             .replace("\\qquad", "    ")
             .replace("\\,", " ")
             .replace("\\;", " ")
             .replace("\\left", "")
             .replace("\\right", "")
             .replace("\\text{", "")
             .replace("\\mathrm{", "");

        // 3. Convert \frac{a}{b} (iteratively for nested simple fractions)
        s = replaceFractions(s);

        // 4. Convert \sqrt[n]{x} and \sqrt{x}
        s = s.replaceAll("\\\\sqrt\\[3\\]\\{([^}]*)\\}", "∛($1)");
        s = s.replaceAll("\\\\sqrt\\{([^}]*)\\}", "√($1)");
        s = s.replace("\\sqrt", "√");

        // 5. Clean leftover Markdown headings ### and bold/code markers into Spans
        s = s.replaceAll("(?m)^#{1,4}\\s+", "");

        // 6. Build Spannable with real SuperscriptSpan (^), SubscriptSpan (_), Bold (**), and Monospace (`)
        return buildSpannable(s);
    }

    private static String replaceFractions(String s) {
        Pattern p = Pattern.compile("\\\\d?frac\\{([^{}]*)\\}\\{([^{}]*)\\}");
        for (int pass = 0; pass < 4; pass++) {
            Matcher m = p.matcher(s);
            if (!m.find()) break;
            StringBuffer sb = new StringBuffer();
            m.reset();
            while (m.find()) {
                String num = m.group(1).trim();
                String den = m.group(2).trim();
                String rep = formatSingleFraction(num, den);
                m.appendReplacement(sb, Matcher.quoteReplacement(rep));
            }
            m.appendTail(sb);
            s = sb.toString();
        }
        return s;
    }

    private static String formatSingleFraction(String num, String den) {
        if ("1".equals(num) && "2".equals(den)) return "½";
        if ("1".equals(num) && "3".equals(den)) return "⅓";
        if ("2".equals(num) && "3".equals(den)) return "⅔";
        if ("1".equals(num) && "4".equals(den)) return "¼";
        if ("3".equals(num) && "4".equals(den)) return "¾";
        String n = isSimpleToken(num) ? num : "(" + num + ")";
        String d = isSimpleToken(den) ? den : "(" + den + ")";
        return n + "/" + d;
    }

    private static boolean isSimpleToken(String t) {
        return t.matches("[a-zA-Z0-9α-ωА-Яа-я]+");
    }

    private static CharSequence buildSpannable(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int len = s.length();
        int i = 0;
        while (i < len) {
            char c = s.charAt(i);

            // Bold **text**
            if (c == '*' && i + 1 < len && s.charAt(i + 1) == '*') {
                int end = s.indexOf("**", i + 2);
                if (end > i + 2 && !s.substring(i + 2, end).contains("\n")) {
                    int startPos = out.length();
                    out.append(s, i + 2, end);
                    out.setSpan(new StyleSpan(Typeface.BOLD), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }

            // Inline code `text`
            if (c == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > i + 1 && !s.substring(i + 1, end).contains("\n")) {
                    int startPos = out.length();
                    out.append(s, i + 1, end);
                    out.setSpan(new TypefaceSpan("monospace"), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }

            // Superscript ^{...} or ^x
            if (c == '^' && i + 1 < len) {
                if (s.charAt(i + 1) == '{') {
                    int close = findMatchingBrace(s, i + 1);
                    if (close > i + 2) {
                        int startPos = out.length();
                        out.append(s, i + 2, close);
                        out.setSpan(new SuperscriptSpan(), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        out.setSpan(new RelativeSizeSpan(0.78f), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        i = close + 1;
                        continue;
                    }
                } else {
                    char next = s.charAt(i + 1);
                    if (Character.isLetterOrDigit(next) || next == '-' || next == '+') {
                        int end = i + 2;
                        while (end < len && Character.isDigit(s.charAt(end))) end++;
                        int startPos = out.length();
                        out.append(s, i + 1, end);
                        out.setSpan(new SuperscriptSpan(), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        out.setSpan(new RelativeSizeSpan(0.78f), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        i = end;
                        continue;
                    }
                }
            }

            // Subscript _{...} or _1 (only when preceded by letter/digit/paren so snake_case isn't broken)
            if (c == '_' && i > 0 && i + 1 < len && Character.isLetterOrDigit(s.charAt(i - 1))) {
                if (s.charAt(i + 1) == '{') {
                    int close = findMatchingBrace(s, i + 1);
                    if (close > i + 2) {
                        int startPos = out.length();
                        out.append(s, i + 2, close);
                        out.setSpan(new SubscriptSpan(), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        out.setSpan(new RelativeSizeSpan(0.78f), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        i = close + 1;
                        continue;
                    }
                } else if (Character.isDigit(s.charAt(i + 1))) {
                    int startPos = out.length();
                    out.append(s.charAt(i + 1));
                    out.setSpan(new SubscriptSpan(), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(0.78f), startPos, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i += 2;
                    continue;
                }
            }

            out.append(c);
            i++;
        }
        return out;
    }

    private static int findMatchingBrace(String s, int openIdx) {
        int depth = 0;
        for (int i = openIdx; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '{') depth++;
            else if (ch == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }
}

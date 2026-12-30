package io.github.alfwchong.voicer.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Builds file names as  Page+Section.
 * - whitespace becomes "_"
 * - a "+" typed inside page or section becomes "-" (so the only "+" is the separator)
 * - / \ ? # % * : " < > | and control characters are removed
 * - each part is capped at 100 characters
 */
public final class FileNamer {
    public static final int MAX_PART = 100;
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private FileNamer() { }

    public static String clean(String s) {
        if (s == null) return "";
        String t = s.trim()
                .replace('+', '-')
                .replaceAll("[/\\\\?#%*:\"<>|\\p{Cntrl}]", "")
                .replaceAll("\\s+", "_");
        return t.length() > MAX_PART ? t.substring(0, MAX_PART) : t;
    }

    public static String baseName(String page, String section) {
        String p = clean(page);
        String s = clean(section);
        if (p.isEmpty() && s.isEmpty()) return "untitled_" + LocalDateTime.now().format(MINUTE);
        return s.isEmpty() ? p : p + "+" + s;
    }

    public static String withTimestamp(String base) {
        return base + "_" + LocalDateTime.now().format(SECOND);
    }

    /** Splits a base name back into {page, section}. */
    public static String[] split(String base) {
        int i = base.indexOf('+');
        if (i < 0) return new String[] {base, ""};
        return new String[] {base.substring(0, i), base.substring(i + 1)};
    }
}

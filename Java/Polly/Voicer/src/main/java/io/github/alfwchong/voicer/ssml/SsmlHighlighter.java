package io.github.alfwchong.voicer.ssml;

import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Syntax colouring for the SSML editor. Styles live in voicer.css. */
public final class SsmlHighlighter {
    private static final Pattern XML = Pattern.compile(
            "(?<COMMENT><!--[\\s\\S]*?-->)"
            + "|(?<ELEMENT>(?<OPEN></?)(?<NAME>[\\w:.-]+)(?<ATTRS>[^<>]*?)(?<CLOSE>/?>))"
            + "|(?<ENTITY>&[\\w#]+;)");
    private static final Pattern ATTR = Pattern.compile(
            "(?<ANAME>[\\w:.-]+)(?<EQ>\\s*=\\s*)(?<AVAL>\"[^\"]*\"|'[^']*')");

    private SsmlHighlighter() { }

    public static StyleSpans<Collection<String>> compute(String text) {
        StyleSpansBuilder<Collection<String>> sb = new StyleSpansBuilder<>();
        Matcher m = XML.matcher(text);
        int last = 0;
        while (m.find()) {
            sb.add(Collections.emptyList(), m.start() - last);
            if (m.group("COMMENT") != null) {
                sb.add(List.of("ssml-comment"), m.end() - m.start());
            } else if (m.group("ENTITY") != null) {
                sb.add(List.of("ssml-entity"), m.end() - m.start());
            } else {
                sb.add(List.of("ssml-bracket"), m.end("OPEN") - m.start("OPEN"));
                sb.add(List.of("ssml-tag"), m.end("NAME") - m.start("NAME"));
                String attrs = m.group("ATTRS");
                if (!attrs.isEmpty()) {
                    Matcher a = ATTR.matcher(attrs);
                    int al = 0;
                    while (a.find()) {
                        sb.add(Collections.emptyList(), a.start() - al);
                        sb.add(List.of("ssml-attr"), a.end("ANAME") - a.start("ANAME"));
                        sb.add(Collections.emptyList(), a.end("EQ") - a.start("EQ"));
                        sb.add(List.of("ssml-value"), a.end("AVAL") - a.start("AVAL"));
                        al = a.end();
                    }
                    if (attrs.length() > al) sb.add(Collections.emptyList(), attrs.length() - al);
                }
                sb.add(List.of("ssml-bracket"), m.end("CLOSE") - m.start("CLOSE"));
            }
            last = m.end();
        }
        sb.add(Collections.emptyList(), text.length() - last);
        return sb.create();
    }
}

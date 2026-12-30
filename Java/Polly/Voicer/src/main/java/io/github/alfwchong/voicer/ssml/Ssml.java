package io.github.alfwchong.voicer.ssml;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Ssml {
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&[A-Za-z]+;|&#[0-9]+;|&#x[0-9A-Fa-f]+;");

    private Ssml() { }

    /** Characters Polly bills for: SSML tags are free, an entity counts as one character. */
    public static int billableCount(String s) {
        if (s == null || s.isEmpty()) return 0;
        String t = TAG.matcher(s).replaceAll("");
        t = ENTITY.matcher(t).replaceAll("_");
        return t.length();
    }

    /** Index in the raw text where the billable count reaches the limit. */
    public static int rawIndexForBillable(String s, int limit) {
        int count = 0, i = 0, n = s.length();
        Matcher m = ENTITY.matcher(s);
        while (i < n) {
            char c = s.charAt(i);
            if (c == '<') {
                int j = s.indexOf('>', i);
                if (j < 0) return i;
                i = j + 1;
                continue;
            }
            if (count == limit) return i;
            if (c == '&') {
                m.region(i, n);
                if (m.lookingAt()) { i = m.end(); count++; continue; }
            }
            count++;
            i++;
        }
        return n;
    }

    public static boolean isPlain(String s) { return s.indexOf('<') < 0; }

    public static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** What is sent to Polly: plain text is escaped, and everything is wrapped in <speak> if needed. */
    public static String toRequest(String s) {
        String t = s == null ? "" : s.trim();
        if (isPlain(t)) return "<speak>" + escape(t) + "</speak>";
        if (t.startsWith("<speak")) return t;
        return "<speak>" + t + "</speak>";
    }

    /** Returns null when the SSML is well-formed, otherwise an error message. */
    public static String validate(String ssml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(new DefaultHandler());
            Document d = b.parse(new InputSource(new StringReader(ssml)));
            if (!"speak".equals(d.getDocumentElement().getNodeName())) return "Root element must be <speak>";
            return null;
        } catch (SAXParseException e) {
            return "Line " + e.getLineNumber() + ", col " + e.getColumnNumber() + ": " + e.getMessage();
        } catch (Exception e) {
            return e.getMessage();
        }
    }
}

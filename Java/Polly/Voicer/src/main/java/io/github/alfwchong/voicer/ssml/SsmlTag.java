package io.github.alfwchong.voicer.ssml;

import java.util.Arrays;
import java.util.List;

/**
 * SSML tag buttons and which Polly engines accept them.
 * Engine letters: S = standard, N = neural, L = long-form, G = generative.
 * Polly's SSML support changes over time. If a tag is rejected or newly
 * supported, edit the engine letters here. See:
 * https://docs.aws.amazon.com/polly/latest/dg/supportedtags.html
 */
public enum SsmlTag {
    PARAGRAPH("p", "Paragraph", "<p>", "</p>", "SNLG", "<p>"),
    SENTENCE("s", "Sentence", "<s>", "</s>", "SNLG", "<s>"),
    BREAK("break", "Pause (500 ms)", "<break time=\"500ms\"/>", "", "SNLG", "<break"),
    EMPHASIS("emphasis", "Emphasize the selection", "<emphasis level=\"strong\">", "</emphasis>", "S", "<emphasis"),
    RATE("rate", "Speaking rate", "<prosody rate=\"slow\">", "</prosody>", "SNLG", "rate="),
    PITCH("pitch", "Pitch", "<prosody pitch=\"high\">", "</prosody>", "S", "pitch="),
    VOLUME("volume", "Volume", "<prosody volume=\"loud\">", "</prosody>", "SNLG", "volume="),
    SAY_AS("say-as", "Spell out as characters", "<say-as interpret-as=\"characters\">", "</say-as>", "SNLG", "<say-as"),
    SUB("sub", "Say an alias instead (fill in alias)", "<sub alias=\"\">", "</sub>", "SNLG", "<sub"),
    PHONEME("phoneme", "IPA pronunciation (fill in ph)", "<phoneme alphabet=\"ipa\" ph=\"\">", "</phoneme>", "SNLG", "<phoneme"),
    LANG("lang", "Foreign-language words", "<lang xml:lang=\"fr-FR\">", "</lang>", "SNLG", "<lang"),
    MARK("mark", "Bookmark (appears in speech marks)", "<mark name=\"m1\"/>", "", "SNLG", "<mark"),
    WHISPER("whisper", "Whisper", "<amazon:effect name=\"whispered\">", "</amazon:effect>", "S", "name=\"whispered\""),
    BREATHS("breaths", "Automatic breathing sounds", "<amazon:auto-breaths>", "</amazon:auto-breaths>", "S", "<amazon:auto-breaths"),
    DRC("drc", "Dynamic range compression", "<amazon:effect name=\"drc\">", "</amazon:effect>", "SN", "name=\"drc\""),
    NEWS("news", "Newscaster speaking style", "<amazon:domain name=\"news\">", "</amazon:domain>", "N", "<amazon:domain");

    private final String label;
    private final String description;
    private final String open;
    private final String close;
    private final String engines;
    private final String signature;

    SsmlTag(String label, String description, String open, String close, String engines, String signature) {
        this.label = label;
        this.description = description;
        this.open = open;
        this.close = close;
        this.engines = engines;
        this.signature = signature;
    }

    public String label() { return label; }
    public String description() { return description; }
    public String open() { return open; }
    public String close() { return close; }

    public boolean supportedBy(String engine) {
        if (engine == null) return true;
        return switch (engine) {
            case "standard" -> engines.contains("S");
            case "neural" -> engines.contains("N");
            case "long-form" -> engines.contains("L");
            case "generative" -> engines.contains("G");
            default -> true;
        };
    }

    /** Labels of tags present in the text that the engine does not accept. */
    public static List<String> unsupportedIn(String text, String engine) {
        return Arrays.stream(values())
                .filter(t -> !t.supportedBy(engine) && text.contains(t.signature))
                .map(t -> t.label).toList();
    }
}

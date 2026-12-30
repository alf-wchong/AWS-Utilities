package io.github.alfwchong.voicer.ui;

import io.github.alfwchong.voicer.aws.VoiceCatalog;
import io.github.alfwchong.voicer.config.Config;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

import java.util.LinkedHashMap;
import java.util.Map;

/** File > Settings. Values are written to ~/.voicer/config.properties. */
public class SettingsDialog extends Dialog<ButtonType> {
    private final Config c;
    private final TextField profile = new TextField();
    private final TextField region = new TextField();
    private final TextField pollyRegion = new TextField();
    private final TextField s3Region = new TextField();
    private final TextField bucket = new TextField();
    private final TextField prefix = new TextField();
    private final TextField engine = new TextField();
    private final TextField language = new TextField();
    private final TextField voice = new TextField();
    private final ComboBox<String> sampleRate =
            new ComboBox<>(FXCollections.observableArrayList("8000", "16000", "22050", "24000"));
    private final ComboBox<String> collision =
            new ComboBox<>(FXCollections.observableArrayList("ASK", "TIMESTAMP", "OVERWRITE"));
    private final TextField cacheDir = new TextField();
    private final Spinner<Integer> cacheMb = new Spinner<>(50, 100_000, 500, 50);
    private final Map<String, TextField> prices = new LinkedHashMap<>();

    public SettingsDialog(Config c) {
        this.c = c;
        setTitle("Voicer settings");
        setHeaderText("Saved to " + Config.FILE);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        profile.setText(c.getProfile());
        region.setText(c.getRegionOverride());
        region.setPromptText(promptFor(c.getProfile()));
        profile.textProperty().addListener((o, a, b) -> region.setPromptText(promptFor(b)));
        pollyRegion.setText(c.getPollyRegionOverride());
        pollyRegion.setPromptText("blank = default region");
        s3Region.setText(c.getS3RegionOverride());
        s3Region.setPromptText("blank = default region");
        bucket.setText(c.getBucket());
        bucket.setPromptText("required, e.g. my-voicer-audio");
        prefix.setText(c.getPrefix());
        engine.setText(c.getEngine());
        engine.setPromptText("standard | neural | long-form | generative");
        language.setText(c.getLanguage());
        voice.setText(c.getVoice());
        sampleRate.setValue(String.valueOf(c.getSampleRate()));
        collision.setValue(c.getCollision());
        cacheDir.setText(c.getCacheDir().toString());
        cacheMb.getValueFactory().setValue(c.getCacheMaxMb());

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(6);
        g.setPadding(new Insets(12));
        int r = 0;
        r = row(g, r, "AWS profile", profile);
        r = row(g, r, "Default region (blank = profile's)", region);
        r = row(g, r, "Polly region", pollyRegion);
        r = row(g, r, "S3 region", s3Region);
        r = row(g, r, "S3 bucket", bucket);
        r = row(g, r, "S3 key prefix", prefix);
        r = row(g, r, "If file exists", collision);
        r = row(g, r, "Default engine", engine);
        r = row(g, r, "Default language code", language);
        r = row(g, r, "Default voice ID", voice);
        r = row(g, r, "MP3 sample rate (Hz)", sampleRate);
        r = row(g, r, "Local cache folder", cacheDir);
        r = row(g, r, "Cache size limit (MB)", cacheMb);
        for (String e : VoiceCatalog.ENGINE_ORDER) {
            TextField f = new TextField(String.valueOf(c.getPrice(e)));
            prices.put(e, f);
            r = row(g, r, "USD per 1M chars, " + VoiceCatalog.engineLabel(e), f);
        }
        ScrollPane sp = new ScrollPane(g);
        sp.setFitToWidth(true);
        sp.setPrefViewportHeight(480);
        getDialogPane().setContent(sp);
        getDialogPane().setPrefWidth(560);
    }

    private static int row(GridPane g, int r, String label, Node field) {
        g.add(new Label(label), 0, r);
        g.add(field, 1, r);
        GridPane.setFillWidth(field, true);
        return r + 1;
    }

    private static String promptFor(String p) {
        String r = Config.profileRegion(p == null || p.isBlank() ? "default" : p.trim());
        return r == null ? "us-east-1 (no region in profile)" : r + " (from profile)";
    }

    public void apply() {
        c.setProfile(profile.getText());
        c.setRegionOverride(region.getText());
        c.setPollyRegionOverride(pollyRegion.getText());
        c.setS3RegionOverride(s3Region.getText());
        c.setBucket(bucket.getText());
        c.setPrefix(prefix.getText());
        c.setCollision(collision.getValue());
        c.setEngine(engine.getText());
        c.setLanguage(language.getText());
        c.setVoice(voice.getText());
        try { c.setSampleRate(Integer.parseInt(sampleRate.getValue())); } catch (NumberFormatException ignore) { }
        c.setCacheDir(cacheDir.getText());
        c.setCacheMaxMb(cacheMb.getValue());
        prices.forEach((e, f) -> {
            try { c.setPrice(e, Double.parseDouble(f.getText().trim())); } catch (NumberFormatException ignore) { }
        });
    }
}


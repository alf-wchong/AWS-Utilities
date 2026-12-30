package io.github.alfwchong.voicer;

import io.github.alfwchong.voicer.aws.AwsClients;
import io.github.alfwchong.voicer.aws.PollyService;
import io.github.alfwchong.voicer.aws.S3Store;
import io.github.alfwchong.voicer.aws.VoiceCatalog;
import io.github.alfwchong.voicer.config.Config;
import io.github.alfwchong.voicer.model.Sidecar;
import io.github.alfwchong.voicer.model.SpeechMark;
import io.github.alfwchong.voicer.model.VoiceInfo;
import io.github.alfwchong.voicer.ssml.Ssml;
import io.github.alfwchong.voicer.ssml.SsmlHighlighter;
import io.github.alfwchong.voicer.ssml.SsmlTag;
import io.github.alfwchong.voicer.ui.LibraryPane;
import io.github.alfwchong.voicer.ui.PlayerPane;
import io.github.alfwchong.voicer.ui.SettingsDialog;
import io.github.alfwchong.voicer.ui.TranscriptPane;
import io.github.alfwchong.voicer.util.Cache;
import io.github.alfwchong.voicer.util.FileNamer;
import io.github.alfwchong.voicer.util.Json;
import io.github.alfwchong.voicer.util.Log;
import io.github.alfwchong.voicer.util.Pricing;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

public class VoicerApp extends Application {
    static final int SYNC_LIMIT = 3_000;
    static final int ASYNC_LIMIT = 100_000;

    private final Config config = Config.load();
    private AwsClients clients = new AwsClients(config);
    private Cache cache = new Cache(config);
    private final VoiceCatalog catalog = new VoiceCatalog();
    private final ExecutorService exec = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "voicer-worker");
        t.setDaemon(true);
        return t;
    });

    private Stage stage;
    private final ComboBox<String> engineBox = new ComboBox<>();
    private final ComboBox<VoiceCatalog.Language> langBox = new ComboBox<>();
    private final ComboBox<VoiceInfo> voiceBox = new ComboBox<>();
    private final TextField pageField = new TextField();
    private final TextField sectionField = new TextField();
    private final Label fileNameLbl = new Label();
    private final CodeArea editor = new CodeArea();
    private final List<TagButton> tagButtons = new ArrayList<>();
    private final Label countLbl = new Label();
    private final Label costLbl = new Label();
    private final Label validLbl = new Label();
    private final Button generateBtn = new Button("Generate  (Ctrl+Enter)");
    private final ProgressIndicator busy = new ProgressIndicator();
    private final Label s3Lbl = new Label("Not saved yet");
    private final Button copyBtn = new Button("Copy");
    private final Label status = new Label("Starting…");
    private final PlayerPane player = new PlayerPane();
    private TranscriptPane transcript;
    private LibraryPane library;

    private boolean longMode = false;
    private boolean askingLength = false;
    private boolean working = false;

    private record TagButton(SsmlTag tag, Button button) { }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> Log.error("Uncaught on " + t.getName(), e));
        Thread.currentThread().setUncaughtExceptionHandler((t, e) -> Log.error("Uncaught on FX thread", e));
        transcript = new TranscriptPane(player);
        library = new LibraryPane(this::refreshLibrary, this::playEntry, this::loadEntrySsml);
        player.setOnTime(transcript::onTime);

        BorderPane root = new BorderPane();
        root.setTop(new VBox(buildMenu(), buildVoiceRow()));
        root.setCenter(buildCenter());
        root.setBottom(buildBottom());

        Scene scene = new Scene(root, 1200, 800);
        scene.getStylesheets().add(getClass().getResource("/voicer.css").toExternalForm());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        stage.setTitle("Voicer");
        for (int size : new int[] {16, 32, 48, 64, 128, 256}) {
            var in = getClass().getResourceAsStream("/icons/voicer-" + size + ".png");
            if (in != null) stage.getIcons().add(new javafx.scene.image.Image(in));
        }
        stage.setScene(scene);
        stage.show();

        updateFileName();
        updateCount();
        loadVoices(false);
        if (config.getBucket().isBlank()) {
            Platform.runLater(() -> {
                info("Welcome to Voicer", "Set your S3 bucket in File > Settings before generating audio.");
                openSettings();
            });
        } else {
            refreshLibrary();
        }
    }

    @Override
    public void stop() {
        player.dispose();
        clients.close();
        exec.shutdownNow();
    }

    // ------------------------------------------------------------------ layout

    private MenuBar buildMenu() {
        MenuItem settings = new MenuItem("Settings…");
        settings.setAccelerator(KeyCombination.keyCombination("Shortcut+,"));
        settings.setOnAction(e -> openSettings());
        MenuItem refresh = new MenuItem("Refresh voices");
        refresh.setOnAction(e -> loadVoices(true));
        MenuItem clear = new MenuItem("Clear editor");
        clear.setOnAction(e -> editor.clear());
        MenuItem exit = new MenuItem("Exit");
        exit.setOnAction(e -> Platform.exit());
        Menu file = new Menu("File", null, settings, refresh, new SeparatorMenuItem(), clear,
                new SeparatorMenuItem(), exit);

        MenuItem keys = new MenuItem("Keyboard shortcuts");
        keys.setOnAction(e -> info("Keyboard shortcuts", """
                Space          Play / Pause
                ← / →          Back / forward 5 seconds
                [ / ]          Slower / faster
                Ctrl+Enter     Generate
                Ctrl+,         Settings

                While typing in the editor or a text field, add Ctrl to the first
                three (Ctrl+Space, Ctrl+← / →, Ctrl+[ / ]) so typing is not interrupted."""));
        MenuItem about = new MenuItem("About Voicer");
        about.setOnAction(e -> info("About Voicer", "Voicer 1.0.0\nAmazon Polly text-to-speech player.\n"
                + "https://github.com/alf-wchong/AWS-Utilities\nMIT License"));
        Menu help = new Menu("Help", null, keys, about);
        return new MenuBar(file, help);
    }

    private Node buildVoiceRow() {
        engineBox.setConverter(new StringConverter<>() {
            @Override public String toString(String s) { return s == null ? "" : VoiceCatalog.engineLabel(s); }
            @Override public String fromString(String s) { return s; }
        });
        engineBox.setOnAction(e -> onEngineChanged());
        langBox.setOnAction(e -> onLanguageChanged());
        voiceBox.setOnAction(e -> updateCount());
        langBox.setPrefWidth(260);
        voiceBox.setPrefWidth(200);

        pageField.setPromptText("Page (optional)");
        sectionField.setPromptText("Section (optional)");
        pageField.setTooltip(new Tooltip("Page the text was copied from"));
        sectionField.setTooltip(new Tooltip("Section of that page"));
        pageField.textProperty().addListener((o, a, b) -> updateFileName());
        sectionField.textProperty().addListener((o, a, b) -> updateFileName());
        HBox.setHgrow(pageField, Priority.ALWAYS);
        HBox.setHgrow(sectionField, Priority.ALWAYS);
        fileNameLbl.getStyleClass().add("muted");

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(6);
        g.setPadding(new Insets(8));
        g.addRow(0, new Label("Engine"), engineBox, new Label("Language"), langBox, new Label("Voice"), voiceBox);
        HBox names = new HBox(8, pageField, new Label("+"), sectionField);
        names.setAlignment(Pos.CENTER_LEFT);
        g.add(new Label("Page / Section"), 0, 1);
        g.add(names, 1, 1, 5, 1);
        g.add(new Label("File name"), 0, 2);
        g.add(fileNameLbl, 1, 2, 5, 1);
        GridPane.setHgrow(names, Priority.ALWAYS);
        return g;
    }

    private Node buildCenter() {
        FlowPane tags = new FlowPane(4, 4);
        tags.setPadding(new Insets(4, 8, 4, 8));
        tags.getChildren().add(new Label("SSML:"));
        for (SsmlTag t : SsmlTag.values()) {
            Button b = new Button(t.label());
            b.getStyleClass().add("tag-button");
            b.setTooltip(new Tooltip(t.description() + "\n" + t.open() + t.close()));
            b.setOnAction(e -> insertTag(t));
            tagButtons.add(new TagButton(t, b));
            tags.getChildren().add(b);
        }

        editor.setParagraphGraphicFactory(LineNumberFactory.get(editor));
        editor.setWrapText(true);
        editor.getStyleClass().add("ssml-editor");
        editor.multiPlainChanges()
                .successionEnds(java.time.Duration.ofMillis(150))
                .subscribe(ignore -> onTextChanged());
        VirtualizedScrollPane<CodeArea> scroll = new VirtualizedScrollPane<>(editor);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        validLbl.getStyleClass().add("muted");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox meta = new HBox(12, validLbl, spacer, costLbl, countLbl);
        meta.setPadding(new Insets(4, 8, 4, 8));
        meta.setAlignment(Pos.CENTER_LEFT);

        VBox left = new VBox(tags, scroll, meta);

        TabPane tabs = new TabPane(new Tab("Transcript", transcript), new Tab("Library", library));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        SplitPane split = new SplitPane(left, tabs);
        split.setOrientation(Orientation.HORIZONTAL);
        split.setDividerPositions(0.64);
        return split;
    }

    private Node buildBottom() {
        generateBtn.getStyleClass().add("primary");
        generateBtn.setOnAction(e -> generate());
        busy.setVisible(false);
        busy.setPrefSize(22, 22);
        copyBtn.setDisable(true);
        copyBtn.setOnAction(e -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(s3Lbl.getText());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(cc);
            setStatus("Copied " + s3Lbl.getText());
        });
        s3Lbl.getStyleClass().add("s3-path");
        HBox.setHgrow(s3Lbl, Priority.ALWAYS);
        s3Lbl.setMaxWidth(Double.MAX_VALUE);
        HBox actions = new HBox(10, generateBtn, busy, new Label("S3:"), s3Lbl, copyBtn);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.setPadding(new Insets(8, 8, 0, 8));

        status.getStyleClass().add("status");
        status.setPadding(new Insets(2, 8, 6, 8));
        return new VBox(actions, player, status);
    }

    // ------------------------------------------------------------------ voices

    private void loadVoices(boolean userRequested) {
        Log.info("Loading voices: profile=" + config.getProfile() + " pollyRegion=" + config.getPollyRegion()
                + " s3Region=" + config.getS3Region()
                + " java=" + System.getProperty("java.version") + " os=" + System.getProperty("os.name"));
        setStatus("Loading voices from Polly (" + config.getPollyRegion() + ")…");
        exec.submit(() -> {
            String msg;
            try {
                catalog.loadFromPolly(clients.polly());
                msg = catalog.size() + " voices loaded from Polly in " + config.getPollyRegion();
            } catch (Exception e) {
                Log.error("Loading voices from Polly failed", e);
                boolean cached = catalog.loadFromCache();
                msg = cached ? "Polly unreachable (" + shortMsg(e) + "). Using saved voice list."
                        : "Could not load voices: " + shortMsg(e);
            }
            String m = msg;
            Platform.runLater(() -> {
                populateEngines();
                setStatus(m);
                if (userRequested) info("Voices", m);
            });
        });
    }

    private void populateEngines() {
        Log.info("Engine dropdown: " + catalog.engines() + ", default " + config.getEngine());
        String keep = engineBox.getValue() != null ? engineBox.getValue() : config.getEngine();
        engineBox.getItems().setAll(catalog.engines());
        engineBox.setValue(engineBox.getItems().contains(keep) ? keep
                : engineBox.getItems().isEmpty() ? null : engineBox.getItems().get(0));
        onEngineChanged();
    }

    private void onEngineChanged() {
        String engine = engineBox.getValue();
        String keep = langBox.getValue() != null ? langBox.getValue().code() : config.getLanguage();
        List<VoiceCatalog.Language> langs = engine == null ? List.of() : catalog.languages(engine);
        langBox.getItems().setAll(langs);
        langBox.setValue(langs.stream().filter(l -> l.code().equals(keep)).findFirst()
                .orElse(langs.stream().filter(l -> l.code().equals("en-US")).findFirst()
                        .orElse(langs.isEmpty() ? null : langs.get(0))));
        for (TagButton tb : tagButtons) tb.button().setDisable(!tb.tag().supportedBy(engine));
        onLanguageChanged();
    }

    private void onLanguageChanged() {
        String engine = engineBox.getValue();
        VoiceCatalog.Language lang = langBox.getValue();
        String keep = voiceBox.getValue() != null ? voiceBox.getValue().id() : config.getVoice();
        List<VoiceInfo> vs = engine == null || lang == null ? List.of() : catalog.voices(engine, lang.code());
        voiceBox.getItems().setAll(vs);
        voiceBox.setValue(vs.stream().filter(v -> v.id().equals(keep)).findFirst()
                .orElse(vs.isEmpty() ? null : vs.get(0)));
        updateCount();
    }

    private void selectVoice(String engine, String langCode, String voiceId) {
        if (engine != null && engineBox.getItems().contains(engine)) engineBox.setValue(engine);
        onEngineChanged();
        langBox.getItems().stream().filter(l -> l.code().equals(langCode)).findFirst().ifPresent(langBox::setValue);
        onLanguageChanged();
        voiceBox.getItems().stream().filter(v -> v.id().equals(voiceId)).findFirst().ifPresent(voiceBox::setValue);
    }

    // ------------------------------------------------------------------ editor

    private void insertTag(SsmlTag t) {
        String sel = editor.getSelectedText();
        editor.replaceSelection(t.open() + sel + t.close());
        if (sel.isEmpty() && !t.close().isEmpty()) {
            editor.moveTo(editor.getCaretPosition() - t.close().length());
        }
        editor.requestFocus();
    }

    private void onTextChanged() {
        String text = editor.getText();
        editor.setStyleSpans(0, SsmlHighlighter.compute(text));
        updateCount();
        validate(text);
    }

    private void validate(String text) {
        validLbl.getStyleClass().removeAll("ok", "error");
        if (text.isBlank()) {
            validLbl.setText("");
            return;
        }
        if (Ssml.isPlain(text)) {
            validLbl.setText("Plain text (sent as SSML)");
            validLbl.getStyleClass().add("ok");
            return;
        }
        String err = Ssml.validate(Ssml.toRequest(text));
        List<String> bad = SsmlTag.unsupportedIn(text, engineBox.getValue());
        if (err != null) {
            validLbl.setText("✖ SSML error: " + err);
            validLbl.getStyleClass().add("error");
        } else if (!bad.isEmpty()) {
            validLbl.setText("⚠ Not supported by " + VoiceCatalog.engineLabel(engineBox.getValue()) + ": "
                    + String.join(", ", bad));
            validLbl.getStyleClass().add("error");
        } else {
            validLbl.setText("✔ Valid SSML");
            validLbl.getStyleClass().add("ok");
        }
    }

    private void updateCount() {
        String text = editor.getText();
        int n = Ssml.billableCount(text);
        if (n <= SYNC_LIMIT) longMode = false;
        countLbl.getStyleClass().removeAll("warn", "error");
        if (longMode) {
            countLbl.setText(String.format("%,d / %,d (long job)", n, ASYNC_LIMIT));
            countLbl.getStyleClass().add("warn");
        } else {
            countLbl.setText(String.format("%,d / %,d", n, SYNC_LIMIT));
        }
        String engine = engineBox.getValue();
        costLbl.setText(engine == null ? "" : String.format("≈ $%.4f (%s)",
                Pricing.estimate(config, engine, n), VoiceCatalog.engineLabel(engine)));

        if (n > ASYNC_LIMIT && !askingLength) {
            askingLength = true;
            Platform.runLater(() -> {
                warn("Text too long", String.format(
                        "Polly accepts at most %,d characters. The text will be truncated.", ASYNC_LIMIT));
                truncateTo(ASYNC_LIMIT);
                askingLength = false;
            });
        } else if (n > SYNC_LIMIT && !longMode && !askingLength) {
            askingLength = true;
            Platform.runLater(() -> askLength(n));
        }
    }

    private void askLength(int n) {
        ButtonType trunc = new ButtonType("Truncate to 3,000", ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType keep = new ButtonType("Keep it all (long job)", ButtonBar.ButtonData.OK_DONE);
        Alert a = new Alert(Alert.AlertType.WARNING, "", trunc, keep);
        a.initOwner(stage);
        a.setTitle("Over 3,000 characters");
        a.setHeaderText(String.format("The text has %,d billable characters.", n));
        a.setContentText("Polly converts up to 3,000 characters directly.\n\n"
                + "Truncate: keep the first 3,000 characters.\n"
                + "Long job: run a background Polly task (up to 100,000 characters). "
                + "It takes longer and writes to S3 first.");
        Optional<ButtonType> r = a.showAndWait();
        if (r.isPresent() && r.get() == keep) {
            longMode = true;
        } else {
            truncateTo(SYNC_LIMIT);
        }
        askingLength = false;
        updateCount();
    }

    private void truncateTo(int limit) {
        String t = editor.getText();
        int cut = Ssml.rawIndexForBillable(t, limit);
        if (cut < t.length()) editor.replaceText(t.substring(0, cut));
    }

    private void updateFileName() {
        fileNameLbl.setText(FileNamer.baseName(pageField.getText(), sectionField.getText()) + ".mp3");
    }

    // ------------------------------------------------------------------ generate

    private void generate() {
        if (working) return;
        String text = editor.getText();
        if (text.isBlank()) { warn("Nothing to say", "Type or paste some text first."); return; }
        if (config.getBucket().isBlank()) { warn("No S3 bucket", "Set the S3 bucket in File > Settings."); return; }
        VoiceInfo voice = voiceBox.getValue();
        String engine = engineBox.getValue();
        if (voice == null || engine == null) { warn("No voice", "Choose an engine, language and voice."); return; }

        int n = Ssml.billableCount(text);
        if (n > SYNC_LIMIT && !longMode) { askLength(n); return; }

        String ssml = Ssml.toRequest(text);
        String err = Ssml.validate(ssml);
        if (err != null) { warn("SSML error", err); return; }
        List<String> bad = SsmlTag.unsupportedIn(text, engine);
        if (!bad.isEmpty() && !confirm("Unsupported tags",
                VoiceCatalog.engineLabel(engine) + " does not accept: " + String.join(", ", bad)
                        + "\nPolly will probably reject the request. Send anyway?")) {
            return;
        }

        String page = pageField.getText();
        String section = sectionField.getText();
        boolean useTask = longMode;
        int sampleRate = config.getSampleRate();
        String lang = langBox.getValue() == null ? voice.languageCode() : langBox.getValue().code();

        setWorking(true);
        setStatus(useTask ? "Starting long Polly job…" : "Synthesizing…");
        exec.submit(() -> {
            try {
                S3Store store = clients.s3Store();
                String base = FileNamer.baseName(page, section);
                String key = store.mp3Key(base);
                if (store.exists(key)) {
                    String choice = config.getCollision();
                    final String existingUri = store.uri(key);
                    if ("ASK".equals(choice)) choice = askOnFx(() -> askCollision(existingUri));
                    if (choice == null) { fx(() -> setStatus("Cancelled.")); return; }
                    if ("TIMESTAMP".equals(choice)) {
                        base = FileNamer.withTimestamp(base);
                        key = store.mp3Key(base);
                    }
                }
                final String finalKey = key;
                final String finalBase = base;
                PollyService polly = new PollyService(clients.polly());
                Path local = cache.pathFor(finalKey);
                List<SpeechMark> marks;

                if (!useTask) {
                    polly.synthesizeToFile(ssml, engine, voice.id(), sampleRate, local);
                    marks = polly.sentenceMarks(ssml, engine, voice.id());
                    fx(() -> setStatus("Uploading to " + store.uri(finalKey) + "…"));
                    store.upload(finalKey, local, "audio/mpeg");
                } else {
                    String tmp = store.tmpPrefix();
                    String audioTask = polly.startTask(ssml, engine, voice.id(), sampleRate,
                            store.bucket(), tmp, false);
                    String marksTask = null;
                    try {
                        marksTask = polly.startTask(ssml, engine, voice.id(), sampleRate,
                                store.bucket(), tmp, true);
                    } catch (Exception ignore) { }
                    String audioUri = polly.waitFor(audioTask, m -> fx(() -> setStatus(m)));
                    String audioKey = store.keyFromUri(audioUri);
                    fx(() -> setStatus("Renaming to " + store.uri(finalKey) + "…"));
                    store.move(audioKey, finalKey);
                    marks = List.of();
                    if (marksTask != null) {
                        try {
                            String mUri = polly.waitFor(marksTask, m -> { });
                            String mKey = store.keyFromUri(mUri);
                            marks = SpeechMark.parseLines(store.getString(mKey));
                            store.delete(mKey);
                        } catch (Exception ignore) { }
                    }
                    fx(() -> setStatus("Downloading audio…"));
                    store.download(finalKey, local);
                }

                Sidecar sc = new Sidecar(text, engine, voice.id(), lang, page, section,
                        Instant.now().toString(), marks);
                store.putJson(store.sidecarKey(finalBase), Json.write(sc));
                cache.trim();

                List<SpeechMark> sentences = sc.sentenceMarks();
                fx(() -> {
                    showSaved(store.uri(finalKey));
                    transcript.setMarks(sentences);
                    setStatus("Saved " + store.uri(finalKey));
                    refreshLibrary();
                    loadPlayer(local);
                });
            } catch (Exception e) {
                fx(() -> error("Generate failed", e));
            } finally {
                fx(() -> setWorking(false));
            }
        });
    }

    private String askCollision(String uri) {
        ButtonType over = new ButtonType("Overwrite");
        ButtonType stamp = new ButtonType("Add timestamp");
        ButtonType cancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, uri + " already exists.", over, stamp, cancel);
        a.initOwner(stage);
        a.setTitle("File exists");
        a.setHeaderText("A file with this name already exists");
        Optional<ButtonType> r = a.showAndWait();
        if (r.isEmpty() || r.get() == cancel) return null;
        return r.get() == over ? "OVERWRITE" : "TIMESTAMP";
    }

    // ------------------------------------------------------------------ library

    private void refreshLibrary() {
        if (config.getBucket().isBlank()) {
            library.setMessage("Set an S3 bucket in File > Settings.");
            return;
        }
        library.setMessage("Loading…");
        exec.submit(() -> {
            try {
                S3Store store = clients.s3Store();
                List<S3Store.Entry> list = store.listMp3();
                fx(() -> {
                    library.setEntries(list);
                    library.setMessage(list.size() + " files in " + store.uri(store.mp3Key("")).replace(".mp3", ""));
                });
            } catch (Exception e) {
                fx(() -> library.setMessage("Could not list S3: " + shortMsg(e)));
            }
        });
    }

    private void playEntry(S3Store.Entry e) {
        if (e == null) return;
        setStatus("Opening " + e.name() + "…");
        exec.submit(() -> {
            try {
                S3Store store = clients.s3Store();
                Path local = cache.pathFor(e.key());
                boolean wasCached = Files.exists(local);
                if (wasCached) {
                    cache.touch(local);
                } else {
                    fx(() -> setStatus("Downloading " + e.name() + "…"));
                    store.download(e.key(), local);
                    cache.trim();
                }
                Sidecar sc = readSidecar(store, e.key());
                List<SpeechMark> sentences = sc == null ? List.of() : sc.sentenceMarks();
                fx(() -> {
                    transcript.setMarks(sentences);
                    showSaved(store.uri(e.key()));
                    setStatus("Playing " + e.name() + (wasCached ? " (cached)" : ""));
                    loadPlayer(local);
                });
            } catch (Exception ex) {
                fx(() -> error("Could not play", ex));
            }
        });
    }

    private void loadEntrySsml(S3Store.Entry e) {
        if (e == null) return;
        exec.submit(() -> {
            try {
                Sidecar sc = readSidecar(clients.s3Store(), e.key());
                if (sc == null) {
                    fx(() -> warn("No saved text", "There is no saved SSML for " + e.name() + "."));
                    return;
                }
                fx(() -> {
                    editor.replaceText(sc.ssml() == null ? "" : sc.ssml());
                    longMode = Ssml.billableCount(editor.getText()) > SYNC_LIMIT;
                    pageField.setText(sc.page() == null ? "" : sc.page());
                    sectionField.setText(sc.section() == null ? "" : sc.section());
                    selectVoice(sc.engine(), sc.languageCode(), sc.voiceId());
                    setStatus("Loaded SSML from " + e.name());
                });
            } catch (Exception ex) {
                fx(() -> error("Could not load", ex));
            }
        });
    }

    private static Sidecar readSidecar(S3Store store, String mp3Key) {
        try {
            return Json.read(store.getString(S3Store.sidecarKeyFor(mp3Key)), Sidecar.class);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ settings

    private void openSettings() {
        SettingsDialog d = new SettingsDialog(config);
        d.initOwner(stage);
        Optional<ButtonType> r = d.showAndWait();
        if (r.isEmpty() || r.get() != ButtonType.OK) return;
        d.apply();
        try {
            config.save();
        } catch (Exception e) {
            error("Could not save settings", e);
            return;
        }
        clients.close();
        clients = new AwsClients(config);
        cache = new Cache(config);
        setStatus("Settings saved. Polly: " + config.getPollyRegion() + ", S3: " + config.getS3Region());
        loadVoices(false);
        refreshLibrary();
        updateCount();
    }

    // ------------------------------------------------------------------ keys

    private void onKey(KeyEvent e) {
        if (e.isShortcutDown() && e.getCode() == KeyCode.ENTER) {
            generate();
            e.consume();
            return;
        }
        Node focus = stage.getScene().getFocusOwner();
        boolean typing = focus instanceof TextInputControl || focus == editor;
        if (typing && !e.isShortcutDown()) return;
        switch (e.getCode()) {
            case SPACE -> player.togglePlay();
            case LEFT -> player.skip(-5);
            case RIGHT -> player.skip(5);
            case OPEN_BRACKET -> player.slower();
            case CLOSE_BRACKET -> player.faster();
            default -> { return; }
        }
        e.consume();
    }

    // ------------------------------------------------------------------ helpers

    private void loadPlayer(Path local) {
        try {
            Log.info("Loading audio " + local + " (" + Files.size(local) + " bytes)");
            player.load(local, true);
        } catch (Throwable t) {
            Log.error("Could not open audio " + local, t);
            error("Could not play the MP3", t);
            setStatus("Audio saved, but playback failed. See ~/.voicer/voicer0.log");
        }
    }

    private void showSaved(String uri) {
        s3Lbl.setText(uri);
        copyBtn.setDisable(false);
    }

    private void setWorking(boolean w) {
        working = w;
        busy.setVisible(w);
        generateBtn.setDisable(w);
    }

    private void setStatus(String s) { status.setText(s); }

    private static void fx(Runnable r) { Platform.runLater(r); }

    private static <T> T askOnFx(Supplier<T> s) throws Exception {
        CompletableFuture<T> f = new CompletableFuture<>();
        Platform.runLater(() -> {
            try { f.complete(s.get()); } catch (Exception e) { f.completeExceptionally(e); }
        });
        return f.get();
    }

    private static String shortMsg(Throwable e) {
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        return m.length() > 200 ? m.substring(0, 200) + "…" : m;
    }

    private void info(String title, String msg) { alert(Alert.AlertType.INFORMATION, title, msg); }
    private void warn(String title, String msg) { alert(Alert.AlertType.WARNING, title, msg); }

    private void alert(Alert.AlertType type, String title, String msg) {
        Alert a = new Alert(type, msg, ButtonType.OK);
        a.initOwner(stage);
        a.setTitle(title);
        a.setHeaderText(title);
        a.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        a.showAndWait();
    }

    private boolean confirm(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, msg, ButtonType.OK, ButtonType.CANCEL);
        a.initOwner(stage);
        a.setTitle(title);
        a.setHeaderText(title);
        return a.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    private void error(String title, Throwable e) {
        Log.error(title, e);
        String m = shortMsg(e);
        String lower = m.toLowerCase();
        if (lower.contains("token") || lower.contains("credential") || lower.contains("expired")) {
            m += "\n\nCheck your AWS credentials. For SSO profiles run:  aws sso login --profile "
                    + config.getProfile();
        }
        setStatus(title + ": " + shortMsg(e));
        alert(Alert.AlertType.ERROR, title, m);
    }
}


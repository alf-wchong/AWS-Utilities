package io.github.alfwchong.voicer.ui;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Playback controls: ±5 s, Play/Pause toggle, speed, seek bar, A-B loop. */
public class PlayerPane extends VBox {
    private static final double MIN_RATE = 0.5, MAX_RATE = 3.0, RATE_STEP = 0.25;

    private MediaPlayer mp;
    private final Slider seek = new Slider(0, 1, 0);
    private final Label time = new Label("0:00 / 0:00");
    private final Button playBtn = new Button("▶  Play");
    private final Button pauseBtn = new Button("⏸  Pause");
    private final Button back = new Button("⏪ 5s");
    private final Button fwd = new Button("5s ⏩");
    private final Button slowerBtn = new Button("Slower");
    private final Button fasterBtn = new Button("Faster");
    private final Label rateLbl = new Label("1.00×");
    private final Button setA = new Button("Set A");
    private final Button setB = new Button("Set B");
    private final Button clearAB = new Button("Clear loop");
    private final Label abLbl = new Label("Loop: off");
    private final BooleanProperty playing = new SimpleBooleanProperty(false);

    private double rate = 1.0;
    private Duration loopA, loopB;
    private Consumer<Duration> onTime = d -> { };

    public PlayerPane() {
        super(6);
        setPadding(new Insets(8));
        getStyleClass().add("player");

        // Play and Pause share one spot; only one is visible at a time.
        playBtn.visibleProperty().bind(playing.not());
        pauseBtn.visibleProperty().bind(playing);
        playBtn.setMinWidth(100);
        pauseBtn.setMinWidth(100);
        StackPane playPause = new StackPane(playBtn, pauseBtn);

        playBtn.setOnAction(e -> play());
        pauseBtn.setOnAction(e -> pause());
        back.setOnAction(e -> skip(-5));
        fwd.setOnAction(e -> skip(5));
        slowerBtn.setOnAction(e -> slower());
        fasterBtn.setOnAction(e -> faster());
        setA.setOnAction(e -> markA());
        setB.setOnAction(e -> markB());
        clearAB.setOnAction(e -> clearLoop());

        back.setTooltip(new Tooltip("Back 5 seconds  (←)"));
        fwd.setTooltip(new Tooltip("Forward 5 seconds  (→)"));
        playBtn.setTooltip(new Tooltip("Play  (Space)"));
        pauseBtn.setTooltip(new Tooltip("Pause  (Space)"));
        slowerBtn.setTooltip(new Tooltip("Slower  ([)"));
        fasterBtn.setTooltip(new Tooltip("Faster  (])"));
        setA.setTooltip(new Tooltip("Mark loop start at the current position"));
        setB.setTooltip(new Tooltip("Mark loop end; playback repeats A to B"));

        seek.setOnMouseReleased(e -> seekTo(Duration.seconds(seek.getValue())));
        seek.valueChangingProperty().addListener((o, was, now) -> {
            if (!now) seekTo(Duration.seconds(seek.getValue()));
        });

        HBox.setHgrow(seek, Priority.ALWAYS);
        HBox bar = new HBox(8, seek, time);
        bar.setAlignment(Pos.CENTER_LEFT);

        HBox controls = new HBox(8, back, playPause, fwd,
                new Separator(Orientation.VERTICAL), slowerBtn, rateLbl, fasterBtn,
                new Separator(Orientation.VERTICAL), setA, setB, clearAB, abLbl);
        controls.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(bar, controls);
        setControlsDisabled(true);
    }

    public void setOnTime(Consumer<Duration> c) { onTime = c == null ? d -> { } : c; }

    public void load(Path file, boolean autoplay) {
        dispose();
        clearLoop();
        Media media = new Media(file.toUri().toString());
        media.setOnError(() -> {
            String m = "Media error: " + media.getError();
            io.github.alfwchong.voicer.util.Log.warn(m);
            time.setText(m);
        });
        mp = new MediaPlayer(media);
        mp.setRate(rate);
        mp.statusProperty().addListener((o, x, s) -> playing.set(s == MediaPlayer.Status.PLAYING));
        mp.setOnReady(() -> {
            seek.setMax(Math.max(0.1, media.getDuration().toSeconds()));
            seek.setValue(0);
            updateTime(Duration.ZERO);
            setControlsDisabled(false);
            if (autoplay) mp.play();
        });
        mp.currentTimeProperty().addListener((o, x, t) -> {
            if (!seek.isValueChanging() && !seek.isPressed()) seek.setValue(t.toSeconds());
            updateTime(t);
            if (loopA != null && loopB != null && t.greaterThanOrEqualTo(loopB)) mp.seek(loopA);
            onTime.accept(t);
        });
        mp.setOnEndOfMedia(() -> {
            if (loopA != null && loopB != null) { mp.seek(loopA); return; }
            mp.stop();
        });
        mp.setOnError(() -> {
            String m = "Playback error: " + mp.getError();
            io.github.alfwchong.voicer.util.Log.warn(m);
            time.setText(m);
        });
    }

    public void play() { if (mp != null) mp.play(); }
    public void pause() { if (mp != null) mp.pause(); }

    public void togglePlay() {
        if (mp == null) return;
        if (playing.get()) pause(); else play();
    }

    public void skip(double seconds) {
        if (mp == null) return;
        Duration t = mp.getCurrentTime().add(Duration.seconds(seconds));
        Duration total = mp.getTotalDuration();
        if (t.lessThan(Duration.ZERO)) t = Duration.ZERO;
        if (total != null && !total.isUnknown() && t.greaterThan(total)) t = total;
        mp.seek(t);
    }

    public void seekTo(Duration d) { if (mp != null) mp.seek(d); }

    public void slower() { setRate(rate - RATE_STEP); }
    public void faster() { setRate(rate + RATE_STEP); }

    private void setRate(double r) {
        rate = Math.max(MIN_RATE, Math.min(MAX_RATE, Math.round(r * 100) / 100.0));
        if (mp != null) mp.setRate(rate);
        rateLbl.setText(String.format("%.2f×", rate));
    }

    private void markA() {
        if (mp == null) return;
        loopA = mp.getCurrentTime();
        if (loopB != null && !loopB.greaterThan(loopA)) loopB = null;
        updateLoopLabel();
    }

    private void markB() {
        if (mp == null) return;
        Duration b = mp.getCurrentTime();
        if (loopA == null) loopA = Duration.ZERO;
        loopB = b.greaterThan(loopA) ? b : null;
        updateLoopLabel();
    }

    private void clearLoop() {
        loopA = null;
        loopB = null;
        updateLoopLabel();
    }

    private void updateLoopLabel() {
        if (loopA == null) abLbl.setText("Loop: off");
        else if (loopB == null) abLbl.setText("A " + fmt(loopA) + " → set B");
        else abLbl.setText("Loop " + fmt(loopA) + " → " + fmt(loopB));
    }

    private void updateTime(Duration t) {
        Duration total = mp == null ? Duration.ZERO : mp.getTotalDuration();
        time.setText(fmt(t) + " / " + (total == null || total.isUnknown() ? "?" : fmt(total)));
    }

    public static String fmt(Duration d) {
        long s = (long) d.toSeconds();
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private void setControlsDisabled(boolean d) {
        for (var n : List.of(seek, playBtn, pauseBtn, back, fwd, setA, setB, clearAB)) n.setDisable(d);
    }

    public void dispose() {
        if (mp != null) {
            mp.stop();
            mp.dispose();
            mp = null;
        }
        playing.set(false);
        setControlsDisabled(true);
    }
}


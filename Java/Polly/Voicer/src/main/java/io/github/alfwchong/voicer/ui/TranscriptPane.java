package io.github.alfwchong.voicer.ui;

import io.github.alfwchong.voicer.model.SpeechMark;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.util.Duration;

import java.util.List;

/** Sentences with timestamps. The current sentence is highlighted; click one to jump to it. */
public class TranscriptPane extends BorderPane {
    private final ListView<SpeechMark> list = new ListView<>();
    private final Label hint = new Label("Sentences appear here after you generate or play a file.");
    private List<SpeechMark> marks = List.of();
    private int current = -1;

    public TranscriptPane(PlayerPane player) {
        hint.setWrapText(true);
        hint.setPadding(new Insets(6));
        list.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(SpeechMark m, boolean empty) {
                super.updateItem(m, empty);
                if (empty || m == null) {
                    setText(null);
                } else {
                    setText(PlayerPane.fmt(Duration.millis(m.time())) + "   " + m.value());
                    setWrapText(true);
                    setPrefWidth(0);
                }
            }
        });
        list.setOnMouseClicked(e -> {
            SpeechMark m = list.getSelectionModel().getSelectedItem();
            if (m != null) player.seekTo(Duration.millis(m.time()));
        });
        setTop(hint);
        setCenter(list);
    }

    public void setMarks(List<SpeechMark> m) {
        marks = m == null ? List.of() : m;
        current = -1;
        list.getItems().setAll(marks);
        hint.setText(marks.isEmpty() ? "No sentence timings for this file."
                : marks.size() + " sentences. Click one to jump to it.");
    }

    public void onTime(Duration t) {
        if (marks.isEmpty()) return;
        long ms = (long) t.toMillis();
        int i = -1;
        for (int k = 0; k < marks.size(); k++) {
            if (marks.get(k).time() <= ms) i = k; else break;
        }
        if (i == current) return;
        current = i;
        if (i >= 0) {
            list.getSelectionModel().select(i);
            list.scrollTo(Math.max(0, i - 2));
        } else {
            list.getSelectionModel().clearSelection();
        }
    }
}

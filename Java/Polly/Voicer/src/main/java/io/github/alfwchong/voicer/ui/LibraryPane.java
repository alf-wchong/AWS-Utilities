package io.github.alfwchong.voicer.ui;

import io.github.alfwchong.voicer.aws.S3Store;
import io.github.alfwchong.voicer.util.FileNamer;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Consumer;

/** Searchable list of MP3s saved in S3. Double-click to play. */
public class LibraryPane extends BorderPane {
    private final ObservableList<S3Store.Entry> all = FXCollections.observableArrayList();
    private final FilteredList<S3Store.Entry> filtered = new FilteredList<>(all, e -> true);
    private final ListView<S3Store.Entry> list = new ListView<>(filtered);
    private final TextField search = new TextField();
    private final Label msg = new Label();

    public LibraryPane(Runnable refresh, Consumer<S3Store.Entry> play, Consumer<S3Store.Entry> loadSsml) {
        search.setPromptText("Search page or section…");
        search.textProperty().addListener((o, a, b) -> {
            String q = b == null ? "" : b.trim().toLowerCase().replaceAll("\\s+", "_");
            filtered.setPredicate(e -> q.isEmpty() || e.name().toLowerCase().contains(q));
        });

        list.setCellFactory(v -> new ListCell<>() {
            @Override
            protected void updateItem(S3Store.Entry e, boolean empty) {
                super.updateItem(e, empty);
                if (empty || e == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    String[] ps = FileNamer.split(e.name());
                    String page = ps[0].isEmpty() ? "—" : ps[0].replace('_', ' ');
                    String section = ps[1].isEmpty() ? "" : "  ›  " + ps[1].replace('_', ' ');
                    setText(page + section);
                    setTooltip(new Tooltip(e.key() + "\n" + e.modified() + "\n" + (e.size() / 1024) + " KB"));
                }
            }
        });
        list.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2) {
                S3Store.Entry e = list.getSelectionModel().getSelectedItem();
                if (e != null) play.accept(e);
            }
        });

        Button playBtn = new Button("Play");
        Button loadBtn = new Button("Load SSML");
        Button refreshBtn = new Button("Refresh");
        playBtn.setOnAction(e -> play.accept(list.getSelectionModel().getSelectedItem()));
        loadBtn.setOnAction(e -> loadSsml.accept(list.getSelectionModel().getSelectedItem()));
        refreshBtn.setOnAction(e -> refresh.run());
        playBtn.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        loadBtn.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        loadBtn.setTooltip(new Tooltip("Load the saved SSML, voice and names into the editor"));

        VBox top = new VBox(6, search, msg);
        top.setPadding(new Insets(6));
        HBox buttons = new HBox(6, playBtn, loadBtn, refreshBtn);
        buttons.setPadding(new Insets(6));
        setTop(top);
        setCenter(list);
        setBottom(buttons);
    }

    public void setEntries(List<S3Store.Entry> entries) { all.setAll(entries); }
    public void setMessage(String m) { msg.setText(m); }
}

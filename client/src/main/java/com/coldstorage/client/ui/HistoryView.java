package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import java.time.*;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class HistoryView {
    private final DashboardApi api;
    private final ComboBox<String> sensorBox = new ComboBox<>();
    private final ComboBox<String> intervalBox = new ComboBox<>(FXCollections.observableArrayList("raw", "1m", "5m", "1h"));
    private final TableView<ReadingPoint> table = new TableView<>();
    private final Label status = new Label();
    private final VBox root;

    public HistoryView(DashboardApi api) {
        this.api = api; intervalBox.setValue("5m");
        table.getColumns().add(col("Thời gian", ReadingPoint::ts));
        table.getColumns().add(col("Nhiệt độ TB (°C)", ReadingPoint::temperature));
        table.getColumns().add(col("Min (°C)", ReadingPoint::minTemp));
        table.getColumns().add(col("Max (°C)", ReadingPoint::maxTemp));
        table.getColumns().add(col("Độ ẩm (%)", ReadingPoint::humidity));
        table.getColumns().add(col("Số mẫu", ReadingPoint::count));
        Button load = new Button("Tải lịch sử"); load.setOnAction(e -> load());
        HBox bar = new HBox(10, new Label("Sensor"), sensorBox, new Label("Interval"), intervalBox, load);
        root = new VBox(12, new Label("Lịch sử số đo"), bar, status, table);
        root.setPadding(new Insets(20)); root.getStyleClass().add("screen");
        VBox.setVgrow(table, Priority.ALWAYS);
    }

    @SuppressWarnings("unchecked")
    private TableColumn<ReadingPoint, Object> col(String title, java.util.function.Function<ReadingPoint, Object> fn) {
        TableColumn<ReadingPoint, Object> c = new TableColumn<>(title);
        c.setCellValueFactory(d -> new javafx.beans.property.SimpleObjectProperty<>(fn.apply(d.getValue())));
        c.setPrefWidth(150); return c;
    }

    public VBox getRoot() { return root; }

    public void load() {
        try {
            if (sensorBox.getItems().isEmpty()) api.sensors().forEach(s -> sensorBox.getItems().add(s.id()));
            if (sensorBox.getValue() == null && !sensorBox.getItems().isEmpty()) sensorBox.setValue(sensorBox.getItems().get(0));
            String id = sensorBox.getValue(); if (id == null) return;
            var h = api.readings(id, Instant.now().minusSeconds(86400), Instant.now(), intervalBox.getValue());
            table.setItems(FXCollections.observableArrayList(h.points()));
            status.setText("%d điểm (tối đa 2000). Dài hạn hãy dùng interval 1h.".formatted(h.points().size()));
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }
}

package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import java.time.*;
import javafx.geometry.Insets;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class SensorDetailView {
    private final DashboardApi api;
    private final ComboBox<String> sensorBox = new ComboBox<>();
    private final LineChart<Number, Number> chart;
    private final Label info = new Label();
    private final VBox root;

    @SuppressWarnings("unchecked")
    public SensorDetailView(DashboardApi api) {
        this.api = api;
        NumberAxis x = new NumberAxis(); x.setLabel("Thời gian (epoch sec)");
        NumberAxis y = new NumberAxis(); y.setLabel("Nhiệt độ °C");
        chart = new LineChart<>(x, y); chart.setTitle("Nhiệt độ realtime / lịch sử");
        Button load = new Button("Tải biểu đồ"); load.setOnAction(e -> load());
        sensorBox.setOnAction(e -> load());
        HBox bar = new HBox(10, new Label("Sensor"), sensorBox, load);
        root = new VBox(12, new Label("Chi tiết cảm biến"), bar, info, chart);
        root.setPadding(new Insets(20)); root.getStyleClass().add("screen");
    }

    public VBox getRoot() { return root; }

    /** Được gọi khi nhấn đúp một dòng sensor ở Dashboard (Stitch 02). */
    public void selectSensor(String sensorId) {
        if (sensorId == null) return;
        if (!sensorBox.getItems().contains(sensorId)) {
            try { api.sensors().forEach(s -> sensorBox.getItems().add(s.id())); } catch (Exception ignored) {}
        }
        sensorBox.setValue(sensorId);
        load();
    }

    public void load() {
        try {
            if (sensorBox.getItems().isEmpty()) api.sensors().forEach(s -> sensorBox.getItems().add(s.id()));
            if (sensorBox.getValue() == null && !sensorBox.getItems().isEmpty()) sensorBox.setValue(sensorBox.getItems().get(0));
            String id = sensorBox.getValue(); if (id == null) return;
            Sensor s = api.sensor(id);
            info.setText("%s — %s | %s | %.1f–%.1f°C".formatted(s.id(), s.name(), s.location(), s.threshold().minTemp(), s.threshold().maxTemp()));
            var hist = api.readings(id, Instant.now().minusSeconds(3600), Instant.now(), "raw");
            XYChart.Series<Number, Number> series = new XYChart.Series<>(); series.setName(id);
            hist.points().forEach(p -> series.getData().add(new XYChart.Data<>(p.ts().getEpochSecond(), p.temperature())));
            chart.getData().setAll(series);
        } catch (Exception ex) { info.setText("Lỗi: " + ex.getMessage()); }
    }
}

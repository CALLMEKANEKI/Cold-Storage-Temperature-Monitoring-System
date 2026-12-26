package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class ThresholdView {
    private final DashboardApi api;
    private final User user;
    private final ComboBox<String> sensorBox = new ComboBox<>();
    private final TextField minF = new TextField(), maxF = new TextField(), breachF = new TextField("2"), hystF = new TextField("0.5");
    private final Label status = new Label();
    private final Button save = new Button("Lưu ngưỡng");
    private final VBox root;

    public ThresholdView(DashboardApi api, User user) {
        this.api = api; this.user = user;
        Button load = new Button("Tải ngưỡng hiện tại"); load.setOnAction(e -> load());
        save.setOnAction(e -> save());
        save.setDisable(user.role() != User.Role.ADMIN);
        GridPane grid = new GridPane(); grid.setHgap(10); grid.setVgap(10);
        grid.addRow(0, new Label("Ngưỡng dưới (°C)"), minF);
        grid.addRow(1, new Label("Ngưỡng trên (°C)"), maxF);
        grid.addRow(2, new Label("Số lần vượt liên tiếp"), breachF);
        grid.addRow(3, new Label("Hysteresis"), hystF);
        String note = user.role() == User.Role.ADMIN ? "Bạn là ADMIN — có thể lưu." : "VIEWER chỉ xem, không sửa được (403).";
        root = new VBox(12, new Label("Cấu hình ngưỡng nhiệt độ"), new HBox(10, new Label("Sensor"), sensorBox, load), grid, save, status, new Label(note));
        root.setPadding(new Insets(20)); root.getStyleClass().add("screen");
    }

    public VBox getRoot() { return root; }

    public void load() {
        try {
            if (sensorBox.getItems().isEmpty()) api.sensors().forEach(s -> sensorBox.getItems().add(s.id()));
            if (sensorBox.getValue() == null && !sensorBox.getItems().isEmpty()) sensorBox.setValue(sensorBox.getItems().get(0));
            var t = api.threshold(sensorBox.getValue());
            minF.setText(String.valueOf(t.minTemp())); maxF.setText(String.valueOf(t.maxTemp()));
            breachF.setText(String.valueOf(t.breachCount())); hystF.setText(String.valueOf(t.hysteresis()));
            status.setText("Đã tải ngưỡng " + t.sensorId() + ", cập nhật " + t.updatedAt());
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }

    private void save() {
        try {
            var req = new UpdateThresholdRequest(Double.parseDouble(minF.getText()), Double.parseDouble(maxF.getText()),
                Integer.parseInt(breachF.getText()), Double.parseDouble(hystF.getText()));
            req.validate(); api.updateThreshold(sensorBox.getValue(), req); status.setText("Đã lưu ngưỡng mới.");
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }
}

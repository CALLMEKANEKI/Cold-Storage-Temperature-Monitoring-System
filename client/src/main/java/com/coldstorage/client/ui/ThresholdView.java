package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Màn 06 - Cấu hình ngưỡng (Stitch 06): giá trị hiện tại, form lớn dễ đọc, VIEWER chỉ xem, xác nhận trước khi lưu. */
public final class ThresholdView {
    private final DashboardApi api;
    private final User user;
    private final ComboBox<Sensor> sensorBox = new ComboBox<>();
    private final TextField minF = new TextField(), maxF = new TextField(), breachF = new TextField("2"), hystF = new TextField("0.5");
    private final Label currentMin = new Label("--");
    private final Label currentMax = new Label("--");
    private final Label status = new Label();
    private final Button save = new Button("Lưu thay đổi");
    private final VBox root;

    public ThresholdView(DashboardApi api, User user) {
        this.api = api; this.user = user;
        Label title = new Label("Cấu hình ngưỡng nhiệt độ");
        title.getStyleClass().add("h1");

        sensorBox.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Sensor s) { return s == null ? "" : s.id() + " - " + s.name() + " (" + s.location() + ")"; }
            @Override public Sensor fromString(String s) { return null; }
        });
        sensorBox.setPrefWidth(420);
        sensorBox.setOnAction(e -> load());

        boolean admin = user.role() == User.Role.ADMIN;
        Label roleBanner = new Label(admin
            ? "Vai trò ADMIN: bạn có thể chỉnh sửa và lưu ngưỡng."
            : "Chế độ chỉ xem (VIEWER): các ô nhập đã bị vô hiệu hóa.");
        roleBanner.getStyleClass().add(admin ? "info-banner" : "error-banner");
        roleBanner.setWrapText(true);

        currentMin.getStyleClass().add("stat-value-sm");
        currentMax.getStyleClass().add("stat-value-sm");
        HBox current = new HBox(12,
            miniCard("Ngưỡng tối thiểu hiện tại", currentMin),
            miniCard("Ngưỡng tối đa hiện tại", currentMax));
        current.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        minF.setPrefWidth(220); maxF.setPrefWidth(220); breachF.setPrefWidth(220); hystF.setPrefWidth(220);
        minF.setDisable(!admin); maxF.setDisable(!admin); breachF.setDisable(!admin); hystF.setDisable(!admin);

        GridPane grid = new GridPane();
        grid.setHgap(14); grid.setVgap(12);
        grid.addRow(0, label("Ngưỡng nhiệt độ tối thiểu (°C)"), minF);
        grid.addRow(1, label("Ngưỡng nhiệt độ tối đa (°C)"), maxF);
        grid.addRow(2, label("Số lần vượt liên tiếp (1–10)"), breachF);
        grid.addRow(3, label("Hysteresis (°C)"), hystF);

        save.getStyleClass().add("primary");
        save.setDisable(!admin);
        save.setOnAction(e -> confirmSave());
        Button reload = new Button("Tải ngưỡng hiện tại");
        reload.setOnAction(e -> load());

        VBox card = new VBox(14,
            new Label("Thiết lập ngưỡng nhiệt độ theo cảm biến"), new Label("Đơn vị: °C"),
            new Label("Chọn cảm biến"), sensorBox, current, grid,
            new HBox(10, reload, save), status);
        card.getChildren().get(0).getStyleClass().add("h2");
        card.getStyleClass().add("card");
        card.setPadding(new Insets(20));
        card.setMaxWidth(760);

        root = new VBox(14, title, roleBanner, card);
        root.setPadding(new Insets(20));
        root.getStyleClass().add("screen");
    }

    private Label label(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("field-label");
        return l;
    }

    private VBox miniCard(String caption, Label value) {
        VBox b = new VBox(4, new Label(caption), value);
        b.getStyleClass().add("card");
        b.setPadding(new Insets(12));
        return b;
    }

    public VBox getRoot() { return root; }

    public void load() {
        try {
            if (sensorBox.getItems().isEmpty()) sensorBox.setItems(FXCollections.observableArrayList(api.sensors()));
            else sensorBox.setItems(FXCollections.observableArrayList(api.sensors()));
            if (sensorBox.getValue() == null && !sensorBox.getItems().isEmpty()) sensorBox.setValue(sensorBox.getItems().get(0));
            Sensor s = sensorBox.getValue(); if (s == null) return;
            var t = api.threshold(s.id());
            minF.setText(UiFormat.oneDecimal(t.minTemp())); maxF.setText(UiFormat.oneDecimal(t.maxTemp()));
            breachF.setText(String.valueOf(t.breachCount())); hystF.setText(UiFormat.oneDecimal(t.hysteresis()));
            currentMin.setText(UiFormat.temp(t.minTemp()));
            currentMax.setText(UiFormat.temp(t.maxTemp()));
            status.setText("Đã tải ngưỡng " + t.sensorId() + ", cập nhật " + UiFormat.time(t.updatedAt()) + ".");
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }

    private void confirmSave() {
        Sensor s = sensorBox.getValue(); if (s == null) return;
        UpdateThresholdRequest req;
        try {
            req = new UpdateThresholdRequest(Double.parseDouble(minF.getText().trim()), Double.parseDouble(maxF.getText().trim()),
                Integer.parseInt(breachF.getText().trim()), Double.parseDouble(hystF.getText().trim()));
            req.validate();
        } catch (Exception ex) {
            status.setText("Kiểm tra hợp lệ: " + ex.getMessage());
            return;
        }
        javafx.scene.control.Alert dialog = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
        dialog.setTitle("Xác nhận lưu thay đổi ngưỡng");
        dialog.setHeaderText("Bạn có chắc chắn muốn cập nhật ngưỡng cho " + s.id() + " không?");
        dialog.setContentText("Mới: %s đến %s • breachCount=%d • hysteresis=%s"
            .formatted(UiFormat.temp(req.minTemp()), UiFormat.temp(req.maxTemp()), req.breachCount(), req.hysteresis()));
        dialog.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.OK) {
                try {
                    api.updateThreshold(s.id(), req);
                    status.setText("Đã lưu ngưỡng mới cho " + s.id() + ".");
                    load();
                } catch (Exception ex) { status.setText("Lỗi lưu ngưỡng: " + ex.getMessage()); }
            }
        });
    }
}

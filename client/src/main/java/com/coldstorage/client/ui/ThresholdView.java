package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.Sensor;
import com.coldstorage.client.model.UpdateThresholdRequest;
import com.coldstorage.client.model.User;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.converter.DoubleStringConverter;
import javafx.util.converter.IntegerStringConverter;

/** Màn 06 - Cấu hình ngưỡng (Stitch 06): combo sensor hiển thị đúng, form 2 cột rộng, validate theo API. */
public final class ThresholdView {
    private final DashboardApi api;
    private final User user;
    private final ComboBox<Sensor> sensorBox = new ComboBox<>();
    private final TextField minF = new TextField();
    private final TextField maxF = new TextField();
    private final TextField breachF = new TextField("2");
    private final TextField hystF = new TextField("0.5");
    private final Label currentMin = new Label("--");
    private final Label currentMax = new Label("--");
    private final Label currentDetail = new Label();
    private final Label status = new Label();
    private final Button save = new Button("Lưu thay đổi");
    private final VBox root;

    public ThresholdView(DashboardApi api, User user) {
        this.api = api;
        this.user = user;

        Label title = new Label("Cấu hình ngưỡng nhiệt độ");
        title.getStyleClass().add("h1");
        Label subtitle = new Label("Thiết lập ngưỡng theo từng cảm biến. Đơn vị: °C. Chỉ ADMIN được lưu (API trả 403 cho VIEWER).");
        subtitle.getStyleClass().add("muted");

        sensorBox.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Sensor s) { return s == null ? "" : s.id() + " — " + s.name() + " (" + s.location() + ")"; }
            @Override public Sensor fromString(String s) { return null; }
        });
        sensorBox.setPrefWidth(520);
        sensorBox.setMaxWidth(Double.MAX_VALUE);
        sensorBox.setOnAction(e -> { if (sensorBox.getValue() != null) loadSensor(sensorBox.getValue()); });

        boolean admin = user.role() == User.Role.ADMIN;
        Label roleBanner = new Label(admin
            ? "Vai trò ADMIN: bạn có thể chỉnh sửa và lưu ngưỡng."
            : "Chế độ chỉ xem (VIEWER): các ô nhập đã bị vô hiệu hóa.");
        roleBanner.getStyleClass().add(admin ? "info-banner" : "error-banner");
        roleBanner.setWrapText(true);

        currentMin.getStyleClass().add("stat-value-sm");
        currentMax.getStyleClass().add("stat-value-sm");
        currentDetail.getStyleClass().add("muted");
        HBox current = new HBox(12,
            miniCard("Ngưỡng tối thiểu hiện tại", currentMin),
            miniCard("Ngưỡng tối đa hiện tại", currentMax));
        current.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        minF.setPromptText("-25.0");
        maxF.setPromptText("-15.0");
        breachF.setPromptText("2");
        hystF.setPromptText("0.5");
        for (TextField f : new TextField[]{minF, maxF, breachF, hystF}) {
            f.setPrefWidth(220);
            f.setDisable(!admin);
        }
        // Formatter tránh nhập chữ: số thực cho nhiệt/hysteresis, số nguyên cho breachCount
        minF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        maxF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        hystF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        breachF.setTextFormatter(new TextFormatter<>(new IntegerStringConverter()));

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(12);
        grid.add(field("Ngưỡng nhiệt độ tối thiểu (°C)", minF), 0, 0);
        grid.add(field("Ngưỡng nhiệt độ tối đa (°C)", maxF), 1, 0);
        grid.add(field("Số lần vượt liên tiếp (1–10)", breachF), 0, 1);
        grid.add(field("Hysteresis (°C, ≥ 0)", hystF), 1, 1);

        save.getStyleClass().add("primary");
        save.setDisable(!admin);
        save.setOnAction(e -> confirmSave());
        Button reload = new Button("Tải lại ngưỡng");
        reload.setOnAction(e -> load());

        Label formTitle = new Label("Thiết lập ngưỡng nhiệt độ theo cảm biến");
        formTitle.getStyleClass().add("h2");
        VBox card = new VBox(14, formTitle,
            field("Chọn cảm biến", sensorBox), current, currentDetail, grid,
            new HBox(10, reload, save), status);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(20));
        card.setMaxWidth(820);

        root = new VBox(14, title, subtitle, roleBanner, card);
        root.setPadding(new Insets(20));
        root.getStyleClass().add("screen");
    }

    private VBox field(String caption, javafx.scene.Node node) {
        Label l = new Label(caption);
        l.getStyleClass().add("field-label");
        return new VBox(6, l, node);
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
            String keepId = sensorBox.getValue() == null ? null : sensorBox.getValue().id();
            var sensors = api.sensors();
            sensorBox.setItems(FXCollections.observableArrayList(sensors));
            Sensor target = sensors.stream().filter(s -> keepId != null && s.id().equals(keepId)).findFirst()
                .orElse(sensors.isEmpty() ? null : sensors.get(0));
            if (target != null) {
                sensorBox.setValue(target);
                loadSensor(target);
            }
        } catch (Exception ex) {
            status.setText("Lỗi tải danh sách cảm biến: " + ex.getMessage());
        }
    }

    public void loadSensor(Sensor sensor) {
        if (sensor == null) return;
        try {
            var t = api.threshold(sensor.id());
            minF.setText(UiFormat.oneDecimal(t.minTemp()));
            maxF.setText(UiFormat.oneDecimal(t.maxTemp()));
            breachF.setText(String.valueOf(t.breachCount()));
            hystF.setText(UiFormat.oneDecimal(t.hysteresis()));
            currentMin.setText(UiFormat.temp(t.minTemp()));
            currentMax.setText(UiFormat.temp(t.maxTemp()));
            currentDetail.setText("Đang cấu hình: " + sensor.id() + " — " + sensor.name() + " (" + sensor.location()
                + ") • Cập nhật: " + UiFormat.time(t.updatedAt()));
            status.setText("");
        } catch (Exception ex) {
            status.setText("Lỗi tải ngưỡng " + sensor.id() + ": " + ex.getMessage());
        }
    }

    private void confirmSave() {
        Sensor s = sensorBox.getValue();
        if (s == null) { status.setText("Chưa chọn cảm biến."); return; }
        UpdateThresholdRequest req;
        try {
            req = new UpdateThresholdRequest(
                parseDouble(minF, "Ngưỡng tối thiểu"),
                parseDouble(maxF, "Ngưỡng tối đa"),
                parseInt(breachF),
                parseDouble(hystF, "Hysteresis"));
            req.validate();
        } catch (Exception ex) {
            status.setText("Kiểm tra hợp lệ: " + ex.getMessage());
            return;
        }
        javafx.scene.control.Alert dialog = new javafx.scene.control.Alert(
            javafx.scene.control.Alert.AlertType.CONFIRMATION);
        dialog.setTitle("Xác nhận lưu thay đổi ngưỡng");
        dialog.setHeaderText("Bạn có chắc chắn muốn cập nhật ngưỡng cho " + s.id() + " không?");
        dialog.setContentText("Mới: %s đến %s • Số lần vượt liên tiếp: %d • Hysteresis: %s °C"
            .formatted(UiFormat.temp(req.minTemp()), UiFormat.temp(req.maxTemp()), req.breachCount(), req.hysteresis()));
        dialog.showAndWait().ifPresent(btn -> {
            if (btn == javafx.scene.control.ButtonType.OK) {
                try {
                    api.updateThreshold(s.id(), req);
                    status.setText("Đã lưu ngưỡng mới cho " + s.id() + ": "
                        + UiFormat.temp(req.minTemp()) + " đến " + UiFormat.temp(req.maxTemp()) + ".");
                    loadSensor(s);
                } catch (Exception ex) {
                    status.setText("Lỗi lưu ngưỡng: " + ex.getMessage());
                }
            }
        });
    }

    static double parseDouble(TextField field, String name) {
        String text = field.getText() == null ? "" : field.getText().trim();
        if (text.isEmpty()) throw new IllegalArgumentException(name + " không được trống.");
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " phải là số, ví dụ -25.0.", ex);
        }
    }

    static int parseInt(TextField field) {
        String text = field.getText() == null ? "" : field.getText().trim();
        if (text.isEmpty()) throw new IllegalArgumentException("Số lần vượt liên tiếp không được trống.");
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Số lần vượt liên tiếp phải là số nguyên từ 1 đến 10.", ex);
        }
    }
}

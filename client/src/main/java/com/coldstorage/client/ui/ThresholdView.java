package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.Sensor;
import com.coldstorage.client.model.UpdateThresholdRequest;
import com.coldstorage.client.model.User;
import java.util.concurrent.atomic.AtomicLong;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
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

/** Màn 06 - Cấu hình ngưỡng: form 2 cột bên trái + biểu đồ xem trước vùng ngưỡng bên phải. */
public final class ThresholdView {
    private final DashboardApi api;
    private final User user;
    private final AtomicLong requestSeq = new AtomicLong();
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
    private final NumberAxis previewX = new NumberAxis(0, 60, 10);
    private final NumberAxis previewY = new NumberAxis();
    private final SafeZoneLineChart previewChart = new SafeZoneLineChart(previewX, previewY);
    private final Label previewSummary = new Label();
    private final VBox root;

    public ThresholdView(DashboardApi api, User user) {
        this.api = api;
        this.user = user;

        Label title = new Label("Cấu hình ngưỡng nhiệt độ");
        title.getStyleClass().add("h1");
        Label subtitle = new Label("Thiết lập ngưỡng theo từng cảm biến. Đơn vị: °C. Chỉ ADMIN được lưu (API trả 403 cho VIEWER).");
        subtitle.getStyleClass().add("muted");

        sensorBox.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(Sensor s) {
                return s == null ? "" : s.id() + " — " + s.name() + " (" + s.location() + ")";
            }
            @Override public Sensor fromString(String s) { return null; }
        });
        sensorBox.setPrefWidth(480);
        sensorBox.setMaxWidth(Double.MAX_VALUE);
        sensorBox.setOnAction(e -> {
            if (sensorBox.getValue() != null) {
                loadSensor(sensorBox.getValue());
            }
        });

        boolean admin = user.role() == User.Role.ADMIN;
        Label roleBanner = new Label(admin
            ? "Vai trò ADMIN: bạn có thể chỉnh sửa và lưu ngưỡng."
            : "Chế độ chỉ xem (VIEWER): các ô nhập đã bị vô hiệu hóa.");
        roleBanner.getStyleClass().add(admin ? "info-banner" : "error-banner");
        roleBanner.setWrapText(true);

        currentMin.getStyleClass().add("stat-value-sm");
        currentMax.getStyleClass().add("stat-value-sm");
        currentDetail.getStyleClass().add("muted");
        currentDetail.setWrapText(true);
        HBox current = new HBox(12,
            miniCard("Ngưỡng tối thiểu hiện tại", currentMin),
            miniCard("Ngưỡng tối đa hiện tại", currentMax));
        current.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        minF.setPromptText("-25.0");
        maxF.setPromptText("-15.0");
        breachF.setPromptText("2");
        hystF.setPromptText("0.5");
        for (TextField f : new TextField[]{minF, maxF, breachF, hystF}) {
            f.setPrefWidth(210);
            f.setDisable(!admin);
        }
        minF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        maxF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        hystF.setTextFormatter(new TextFormatter<>(new DoubleStringConverter()));
        breachF.setTextFormatter(new TextFormatter<>(new IntegerStringConverter()));

        minF.textProperty().addListener((o, a, b) -> updatePreviewChart());
        maxF.textProperty().addListener((o, a, b) -> updatePreviewChart());
        hystF.textProperty().addListener((o, a, b) -> updatePreviewChart());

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
        UiMotion.installPressFeedback(save);
        Button reload = new Button("Tải lại ngưỡng");
        reload.setOnAction(e -> load());
        UiMotion.installPressFeedback(reload);

        Label formTitle = new Label("Thiết lập ngưỡng nhiệt độ theo cảm biến");
        formTitle.getStyleClass().add("h2");
        VBox formCard = new VBox(14, formTitle,
            field("Chọn cảm biến", sensorBox), current, currentDetail, grid,
            new HBox(10, reload, save), status);
        formCard.getStyleClass().add("card");
        formCard.setPadding(new Insets(20));
        formCard.setPrefWidth(540);
        formCard.setMinWidth(460);

        previewX.setLabel("Mô phỏng (phút)");
        previewY.setLabel("Nhiệt độ (°C)");
        previewChart.setTitle("Xem trước vùng an toàn & ngưỡng");
        previewSummary.getStyleClass().add("muted");
        previewSummary.setWrapText(true);

        Label previewTitle = new Label("Biểu đồ xem trước ngưỡng");
        previewTitle.getStyleClass().add("h2");
        VBox previewCard = new VBox(10, previewTitle, previewChart, previewSummary);
        previewCard.getStyleClass().add("card");
        previewCard.setPadding(new Insets(20));
        VBox.setVgrow(previewChart, Priority.ALWAYS);

        HBox body = new HBox(16, formCard, previewCard);
        HBox.setHgrow(previewCard, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);

        root = new VBox(14, title, subtitle, roleBanner, body);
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

    public VBox getRoot() {
        return root;
    }

    public void load() {
        long seq = requestSeq.incrementAndGet();
        Sensor keep = sensorBox.getValue();
        api.sensors().whenComplete((sensors, ex) -> Platform.runLater(() -> {
            if (seq != requestSeq.get()) {
                return;
            }
            if (ex != null) {
                status.setText("Lỗi tải danh sách cảm biến: " + messageOf(ex));
                return;
            }
            sensorBox.getItems().setAll(sensors);
            Sensor target = sensors.stream()
                .filter(s -> keep != null && s.id().equals(keep.id()))
                .findFirst()
                .orElse(sensors.isEmpty() ? null : sensors.get(0));
            sensorBox.setValue(target);
            if (target != null) {
                loadSensor(target);
            }
        }));
    }

    public void loadSensor(Sensor sensor) {
        if (sensor == null) {
            return;
        }
        long seq = requestSeq.incrementAndGet();
        api.threshold(sensor.id()).whenComplete((t, ex) -> Platform.runLater(() -> {
            if (seq != requestSeq.get()) {
                return;
            }
            if (ex != null) {
                status.setText("Lỗi tải ngưỡng " + sensor.id() + ": " + messageOf(ex));
                return;
            }
            minF.setText(UiFormat.oneDecimal(t.minTemp()));
            maxF.setText(UiFormat.oneDecimal(t.maxTemp()));
            breachF.setText(String.valueOf(t.breachCount()));
            hystF.setText(UiFormat.oneDecimal(t.hysteresis()));
            currentMin.setText(UiFormat.temp(t.minTemp()));
            currentMax.setText(UiFormat.temp(t.maxTemp()));
            currentDetail.setText("Đang cấu hình: " + sensor.id() + " — " + sensor.name() + " ("
                + sensor.location() + ") • Cập nhật: " + UiFormat.time(t.updatedAt()));
            status.setText("");
            updatePreviewChart();
        }));
    }

    private void updatePreviewChart() {
        Double minVal = tryParseDouble(minF.getText());
        Double maxVal = tryParseDouble(maxF.getText());
        Double hystVal = tryParseDouble(hystF.getText());
        if (minVal == null || maxVal == null || minVal >= maxVal) {
            previewChart.setSafeRange(null, null);
            previewSummary.setText("Nhập Min < Max để xem trước vùng an toàn trên biểu đồ.");
            return;
        }

        double mid = (minVal + maxVal) / 2.0;
        double amp = (maxVal - minVal) * 0.42;
        XYChart.Series<Number, Number> sample = new XYChart.Series<>();
        sample.setName("Nhiệt độ mô phỏng (°C)");
        for (int m = 0; m <= 60; m += 5) {
            double y = mid + Math.sin(m / 10.0) * amp;
            sample.getData().add(new XYChart.Data<>(m, y));
        }

        XYChart.Series<Number, Number> minSeries = new XYChart.Series<>();
        minSeries.setName("Ngưỡng dưới (" + UiFormat.temp(minVal) + ")");
        minSeries.getData().add(new XYChart.Data<>(0, minVal));
        minSeries.getData().add(new XYChart.Data<>(60, minVal));

        XYChart.Series<Number, Number> maxSeries = new XYChart.Series<>();
        maxSeries.setName("Ngưỡng trên (" + UiFormat.temp(maxVal) + ")");
        maxSeries.getData().add(new XYChart.Data<>(0, maxVal));
        maxSeries.getData().add(new XYChart.Data<>(60, maxVal));

        previewChart.setSafeRange(minVal, maxVal);
        previewChart.getData().setAll(sample, minSeries, maxSeries);
        if (minSeries.getNode() != null) minSeries.getNode().getStyleClass().add("threshold-min");
        if (maxSeries.getNode() != null) maxSeries.getNode().getStyleClass().add("threshold-max");

        previewY.setAutoRanging(false);
        double lo = Math.floor(minVal - Math.max(2.0, (maxVal - minVal) * 0.35));
        double hi = Math.ceil(maxVal + Math.max(2.0, (maxVal - minVal) * 0.35));
        previewY.setLowerBound(lo);
        previewY.setUpperBound(hi);
        previewY.setTickUnit(Math.max(1, Math.round((hi - lo) / 6.0)));

        double h = hystVal == null ? 0.5 : Math.max(0, hystVal);
        previewSummary.setText("Vùng an toàn tô xanh: %s đến %s • Phục hồi khi vào trong ngưỡng ± %s °C."
            .formatted(UiFormat.temp(minVal), UiFormat.temp(maxVal), UiFormat.oneDecimal(h)));
    }

    private static Double tryParseDouble(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void confirmSave() {
        Sensor s = sensorBox.getValue();
        if (s == null) {
            status.setText("Chưa chọn cảm biến.");
            return;
        }
        UpdateThresholdRequest req;
        try {
            req = new UpdateThresholdRequest(parseDouble(minF, "Ngưỡng tối thiểu"),
                parseDouble(maxF, "Ngưỡng tối đa"), parseInt(breachF),
                parseDouble(hystF, "Hysteresis"));
            req.validate();
        } catch (Exception ex) {
            status.setText("Kiểm tra hợp lệ: " + ex.getMessage());
            return;
        }
        Alert dialog = new Alert(Alert.AlertType.CONFIRMATION);
        dialog.setTitle("Xác nhận lưu thay đổi ngưỡng");
        dialog.setHeaderText("Bạn có chắc chắn muốn cập nhật ngưỡng cho " + s.id() + " không?");
        dialog.setContentText("Mới: %s đến %s • Số lần vượt liên tiếp: %d • Hysteresis: %s °C"
            .formatted(UiFormat.temp(req.minTemp()), UiFormat.temp(req.maxTemp()),
                req.breachCount(), req.hysteresis()));
        dialog.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.OK) {
                api.updateThreshold(s.id(), req).whenComplete((t, ex) -> Platform.runLater(() -> {
                    if (ex != null) {
                        status.setText("Lỗi lưu ngưỡng: " + messageOf(ex));
                        return;
                    }
                    status.setText("Đã lưu ngưỡng mới cho " + s.id() + ": "
                        + UiFormat.temp(req.minTemp()) + " đến " + UiFormat.temp(req.maxTemp()) + ".");
                    loadSensor(s);
                }));
            }
        });
    }

    static double parseDouble(TextField field, String name) {
        String text = field.getText() == null ? "" : field.getText().trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(name + " không được trống.");
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " phải là số, ví dụ -25.0.", ex);
        }
    }

    static int parseInt(TextField field) {
        String text = field.getText() == null ? "" : field.getText().trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Số lần vượt liên tiếp không được trống.");
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Số lần vượt liên tiếp phải là số nguyên từ 1 đến 10.", ex);
        }
    }

    private String messageOf(Throwable ex) {
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }
}

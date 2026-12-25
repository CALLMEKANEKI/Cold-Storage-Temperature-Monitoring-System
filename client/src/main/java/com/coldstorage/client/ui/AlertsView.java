package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.Alert;
import java.util.List;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Màn 05 - Quản lý cảnh báo (Stitch 05): thẻ tổng, lọc nhanh, bảng + chi tiết + ACK. */
public final class AlertsView {
    private final DashboardApi api;
    private final ComboBox<String> statusBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả", "Chưa ACK", "Đã ACK"));
    private final ComboBox<String> severityBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả mức độ", "CRITICAL", "WARNING"));
    private final ComboBox<String> typeBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả loại", "HIGH_TEMP", "LOW_TEMP", "SENSOR_OFFLINE", "DATA_ANOMALY"));
    private final ComboBox<String> sensorBox = new ComboBox<>();
    private final TableView<Alert> table = new TableView<>();
    private final Label status = new Label();
    private final Label detail = new Label();
    private final Button ackBtn = new Button("Xác nhận đã xử lý (ACK)");
    private final Label statTotal = new Label("-");
    private final Label statCritical = new Label("-");
    private final Label statWarning = new Label("-");
    private final Label statOffline = new Label("-");
    private final VBox root;
    private List<Alert> allOpen = List.of();

    public AlertsView(DashboardApi api) {
        this.api = api;
        statusBox.setValue("Tất cả"); severityBox.setValue("Tất cả mức độ"); typeBox.setValue("Tất cả loại");
        Label title = new Label("Quản lý cảnh báo");
        title.getStyleClass().add("h1");

        HBox stats = new HBox(12,
            statCard("Tổng cảnh báo đang mở", statTotal), statCard("CRITICAL", statCritical),
            statCard("WARNING", statWarning), statCard("Sensor Offline", statOffline));
        stats.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        buildTable();
        table.getSelectionModel().selectedItemProperty().addListener((o, oldV, newV) -> showDetail(newV));

        Button apply = new Button("Áp dụng bộ lọc"); apply.getStyleClass().add("primary"); apply.setOnAction(e -> refresh());
        Button reset = new Button("Đặt lại bộ lọc"); reset.setOnAction(e -> {
            statusBox.setValue("Tất cả"); severityBox.setValue("Tất cả mức độ"); typeBox.setValue("Tất cả loại"); sensorBox.setValue(null); refresh();
        });
        ackBtn.getStyleClass().add("primary");
        ackBtn.setOnAction(e -> acknowledge());

        HBox filters = new HBox(8, new Label("Trạng thái ACK"), statusBox, new Label("Mức độ"), severityBox,
            new Label("Loại"), typeBox, new Label("Cảm biến"), sensorBox, apply, reset);
        filters.setSpacing(8);

        detail.setWrapText(true);
        detail.getStyleClass().add("muted");
        VBox detailCard = new VBox(10, new Label("Chi tiết cảnh báo"), detail, ackBtn);
        detailCard.getStyleClass().add("card");
        detailCard.setPadding(new Insets(14));

        VBox tableCard = new VBox(10, filters, status, table);
        tableCard.getStyleClass().add("card");
        tableCard.setPadding(new Insets(16));
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setPrefHeight(340);

        HBox bottom = new HBox(12, tableCard, detailCard);
        HBox.setHgrow(tableCard, Priority.ALWAYS);
        detailCard.setPrefWidth(320);
        VBox.setVgrow(bottom, Priority.ALWAYS);

        root = new VBox(14, title, stats, bottom);
        root.setPadding(new Insets(20));
        root.getStyleClass().add("screen");
    }

    private VBox statCard(String caption, Label value) {
        value.getStyleClass().add("stat-value-sm");
        VBox box = new VBox(4, new Label(caption), value);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(14));
        return box;
    }

    @SuppressWarnings("unchecked")
    private void buildTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().setAll(
            col("Mã", a -> "#" + a.id(), 70),
            col("Thời gian", a -> UiFormat.time(a.raisedAt()), 150),
            col("Cảm biến", Alert::sensorId, 100),
            col("Mức độ & Loại", a -> a.severity() + " / " + a.type(), 190),
            col("Mô tả sự cố", Alert::message, 320),
            col("Trạng thái", a -> a.status() == Alert.Status.ACTIVE ? "Chưa ACK" : a.status().name(), 130),
            col("Thao tác", a -> a.status() == Alert.Status.ACTIVE ? "ACK" : "Xem", 90));
        table.setPlaceholder(new Label("Không có cảnh báo phù hợp bộ lọc."));
    }

    private TableColumn<Alert, String> col(String title, java.util.function.Function<Alert, String> fn, double w) {
        TableColumn<Alert, String> c = new TableColumn<>(title);
        c.setCellValueFactory(d -> new SimpleStringProperty(fn.apply(d.getValue())));
        c.setPrefWidth(w);
        return c;
    }

    public VBox getRoot() { return root; }

    public void refresh() {
        try {
            if (sensorBox.getItems().isEmpty()) {
                sensorBox.getItems().add("Tất cả cảm biến");
                api.sensors().forEach(s -> sensorBox.getItems().add(s.id()));
                sensorBox.setValue("Tất cả cảm biến");
            }
            var open = api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 100).items();
            allOpen = open;
            statTotal.setText(String.valueOf(open.size()));
            statCritical.setText(String.valueOf(open.stream().filter(a -> a.severity() == Alert.Severity.CRITICAL).count()));
            statWarning.setText(String.valueOf(open.stream().filter(a -> a.severity() == Alert.Severity.WARNING).count()));
            statOffline.setText(String.valueOf(open.stream().filter(a -> a.type() == Alert.Type.SENSOR_OFFLINE).count()));

            String st = statusBox.getValue();
            String sev = severityBox.getValue();
            String ty = typeBox.getValue();
            String sid = sensorBox.getValue();
            List<Alert> filtered = open.stream()
                .filter(a -> st == null || st.equals("Tất cả") || (st.equals("Chưa ACK") && a.status() == Alert.Status.ACTIVE) || (st.equals("Đã ACK") && a.status() == Alert.Status.ACKNOWLEDGED))
                .filter(a -> sev == null || sev.equals("Tất cả mức độ") || a.severity().name().equals(sev))
                .filter(a -> ty == null || ty.equals("Tất cả loại") || a.type().name().equals(ty))
                .filter(a -> sid == null || sid.equals("Tất cả cảm biến") || a.sensorId().equals(sid))
                .toList();
            table.setItems(FXCollections.observableArrayList(filtered));
            status.setText("Danh sách cảnh báo (%d kết quả)".formatted(filtered.size()));
            if (!filtered.isEmpty()) table.getSelectionModel().selectFirst();
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }

    private void showDetail(Alert a) {
        if (a == null) { detail.setText("Chọn một dòng để xem chi tiết."); ackBtn.setDisable(true); return; }
        detail.setText("%s • %s\nCảm biến: %s\nGiá trị đo: %s | Ngưỡng: %s\nThời gian tạo: %s\nTrạng thái xử lý: %s\nMô tả: %s%s"
            .formatted(a.severity(), a.type(), a.sensorId(),
                a.value() == null ? "--" : UiFormat.oneDecimal(a.value()),
                a.threshold() == null ? "--" : UiFormat.oneDecimal(a.threshold()),
                UiFormat.time(a.raisedAt()),
                a.status() == Alert.Status.ACTIVE ? "Chưa xác nhận (Open)" : a.status().name(),
                a.message(),
                a.acknowledgedBy() == null ? "" : "\nĐã ACK bởi: " + a.acknowledgedBy() + " lúc " + UiFormat.time(a.acknowledgedAt())));
        ackBtn.setDisable(a.status() != Alert.Status.ACTIVE);
    }

    private void acknowledge() {
        Alert a = table.getSelectionModel().getSelectedItem();
        if (a == null) return;
        try {
            api.acknowledge(a.id());
            refresh();
            status.setText("Đã ACK cảnh báo #" + a.id());
        } catch (Exception ex) { status.setText("Lỗi ACK: " + ex.getMessage()); }
    }
}

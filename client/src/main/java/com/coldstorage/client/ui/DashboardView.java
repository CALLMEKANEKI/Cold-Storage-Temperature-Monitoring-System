package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Màn 02 - Tổng quan (Stitch 02): header -> 4 thẻ đều hàng -> cảnh báo gần đây -> bảng sensor vừa khung. */
public final class DashboardView {
    private final DashboardApi api;
    private final ObservableList<Sensor> sensorRows = FXCollections.observableArrayList();
    private final TableView<Sensor> table = new TableView<>(sensorRows);
    private final Label totalValue = new Label("-");
    private final Label onlineValue = new Label("-");
    private final Label offlineValue = new Label("-");
    private final Label alertsValue = new Label("-");
    private final Label totalSub = new Label();
    private final Label onlineSub = new Label();
    private final Label offlineSub = new Label();
    private final Label alertsSub = new Label();
    private final Label statusLine = new Label();
    private final VBox recentAlerts = new VBox(8);
    private final VBox root;
    private Consumer<String> onSensorSelected = id -> {};
    private List<Alert> currentAlerts = List.of();

    public DashboardView(DashboardApi api) {
        this.api = api;

        Label title = new Label("Tổng quan hệ thống");
        title.getStyleClass().add("h1");
        statusLine.getStyleClass().add("muted");
        Button refresh = new Button("Làm mới");
        refresh.setOnAction(e -> refresh());
        HBox header = new HBox(12, title, statusLine, refresh);
        header.setSpacing(12);
        HBox.setHgrow(statusLine, Priority.ALWAYS);

        HBox stats = new HBox(12,
            statCard("Tổng số cảm biến", totalValue, totalSub),
            statCard("Sensor Online", onlineValue, onlineSub),
            statCard("Sensor Offline", offlineValue, offlineSub),
            statCard("Cảnh báo đang mở", alertsValue, alertsSub));

        buildTable();
        table.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && table.getSelectionModel().getSelectedItem() != null) {
                onSensorSelected.accept(table.getSelectionModel().getSelectedItem().id());
            }
        });

        Label alertsTitle = new Label("Cảnh báo gần đây");
        alertsTitle.getStyleClass().add("h2");
        Label alertsHint = new Label("Các cảnh báo đang mở mới nhất. Nhấn đúp vào một dòng sensor ở bảng dưới để xem chi tiết.");
        alertsHint.getStyleClass().add("muted");
        alertsHint.setWrapText(true);
        VBox alertsCard = new VBox(10, alertsTitle, alertsHint, recentAlerts);
        alertsCard.getStyleClass().add("card");
        alertsCard.setPadding(new Insets(16));

        Label tableTitle = new Label("Trạng thái cảm biến hiện tại");
        tableTitle.getStyleClass().add("h2");
        Label tableHint = new Label("Nhấn đúp vào một dòng để xem chi tiết cảm biến.");
        tableHint.getStyleClass().add("muted");
        VBox tableCard = new VBox(10, tableTitle, tableHint, table);
        tableCard.getStyleClass().add("card");
        tableCard.setPadding(new Insets(16));
        VBox.setVgrow(table, Priority.ALWAYS);
        table.setPrefHeight(260);

        VBox content = new VBox(14, header, stats, alertsCard, tableCard);
        content.setPadding(new Insets(20));
        content.getStyleClass().add("screen");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("screen");

        root = new VBox(scroll);
        root.getStyleClass().add("screen");
        VBox.setVgrow(scroll, Priority.ALWAYS);
    }

    private VBox statCard(String caption, Label value, Label sub) {
        value.getStyleClass().add("stat-value");
        sub.getStyleClass().add("muted");
        sub.setWrapText(true);
        VBox box = new VBox(4, new Label(caption), value, sub);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(16));
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    @SuppressWarnings("unchecked")
    private void buildTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<Sensor, String> idCol = col("Mã sensor", s -> s.id());
        TableColumn<Sensor, String> nameCol = col("Tên sensor", Sensor::name);
        TableColumn<Sensor, String> locCol = col("Khu vực kho", Sensor::location);
        TableColumn<Sensor, String> tempCol = col("Nhiệt độ hiện tại", this::formatReading);
        TableColumn<Sensor, String> humCol = col("Độ ẩm", s -> s.latestReading() == null ? "-- %" : UiFormat.hum(s.latestReading().humidity()));
        TableColumn<Sensor, String> statusCol = col("Trạng thái", this::statusText);
        TableColumn<Sensor, String> seenCol = col("Cập nhật gần nhất", s -> UiFormat.time(s.lastSeenAt()));
        idCol.setPrefWidth(95); nameCol.setPrefWidth(190); locCol.setPrefWidth(170);
        tempCol.setPrefWidth(140); humCol.setPrefWidth(95); statusCol.setPrefWidth(130); seenCol.setPrefWidth(170);
        table.getColumns().setAll(idCol, nameCol, locCol, tempCol, humCol, statusCol, seenCol);
        table.setPlaceholder(new Label("Chưa có dữ liệu cảm biến"));
    }

    private TableColumn<Sensor, String> col(String title, java.util.function.Function<Sensor, String> fn) {
        TableColumn<Sensor, String> c = new TableColumn<>(title);
        c.setCellValueFactory(d -> new SimpleStringProperty(fn.apply(d.getValue())));
        return c;
    }

    public VBox getRoot() { return root; }

    public void setOnSensorSelected(Consumer<String> handler) {
        onSensorSelected = handler == null ? id -> {} : handler;
    }

    public void refresh() {
        try {
            DashboardSummary s = api.summary();
            List<Sensor> sensors = api.sensors();
            long zones = sensors.stream().map(Sensor::location).distinct().count();
            double pct = s.sensorsTotal() == 0 ? 0 : (100.0 * s.sensorsOnline() / s.sensorsTotal());

            totalValue.setText(String.valueOf(s.sensorsTotal()));
            totalSub.setText(zones + " khu vực kho");
            onlineValue.setText(String.valueOf(s.sensorsOnline()));
            onlineSub.setText("%.0f%% hoạt động".formatted(pct));
            offlineValue.setText(String.valueOf(s.sensorsOffline()));
            offlineSub.setText(s.sensorsOffline() > 0 ? "Vượt ngưỡng mất tín hiệu" : "Không có sensor mất tín hiệu");
            alertsValue.setText(String.valueOf(s.activeAlerts()));

            var page = api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 50);
            currentAlerts = page.items().stream()
                .sorted(Comparator.comparing(Alert::raisedAt, Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .toList();
            long warnings = currentAlerts.stream()
                .filter(a -> a.status() != Alert.Status.RESOLVED && a.severity() == Alert.Severity.WARNING).count();
            alertsSub.setText(s.criticalAlerts() + " CRITICAL • " + warnings + " WARNING");

            sensorRows.setAll(sensors);
            renderRecentAlerts();
            statusLine.setText("WebSocket: Đã kết nối | Cập nhật: " + UiFormat.time(s.updatedAt()));
        } catch (Exception ex) {
            statusLine.setText("Lỗi tải dữ liệu: " + ex.getMessage());
        }
    }

    public void onReading(RealtimeEvents.ReadingNew ev) {
        for (int i = 0; i < sensorRows.size(); i++) {
            Sensor s = sensorRows.get(i);
            if (s.id().equals(ev.sensorId())) {
                sensorRows.set(i, s.withLatestReading(ev.toReading()));
                table.refresh();
                break;
            }
        }
        statusLine.setText("WebSocket: Đã kết nối | Cập nhật: " + UiFormat.time(Instant.now()));
    }

    public void onAlertUpdated() { refresh(); }

    private void renderRecentAlerts() {
        recentAlerts.getChildren().clear();
        if (currentAlerts.isEmpty()) {
            Label empty = new Label("Không có cảnh báo đang mở.");
            empty.getStyleClass().add("muted");
            recentAlerts.getChildren().add(empty);
            return;
        }
        for (Alert a : currentAlerts.stream().limit(3).toList()) {
            Label sev = new Label(a.severity().name());
            sev.getStyleClass().add(a.severity() == Alert.Severity.CRITICAL ? "badge-critical" : "badge-warning");
            Label type = new Label(a.type().name());
            type.getStyleClass().add("muted");
            String ack = a.status() == Alert.Status.ACTIVE ? "Chưa ACK" : "Đã ACK";
            Label text = new Label("%s — %s • %s • %s".formatted(a.message(), a.sensorId(), UiFormat.time(a.raisedAt()), ack));
            text.setWrapText(true);
            HBox row = new HBox(10, sev, type, text);
            HBox.setHgrow(text, Priority.ALWAYS);
            recentAlerts.getChildren().add(row);
        }
    }

    private String formatReading(Sensor s) {
        if (s.latestReading() == null) return "-- °C";
        double t = s.latestReading().temperature();
        String suffix = t > s.threshold().maxTemp() ? " (Vượt)" : t < s.threshold().minTemp() ? " (Thấp)" : "";
        return UiFormat.temp(t) + suffix;
    }

    private String statusText(Sensor s) {
        String base = s.status() == Sensor.Status.ONLINE ? "Online" : "Offline";
        return s.latestReading() != null && s.latestReading().doorOpen() ? base + " • Cửa mở" : base;
    }
}

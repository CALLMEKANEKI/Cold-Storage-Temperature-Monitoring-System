package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Màn 02 - Tổng quan (theo Stitch 02): 4 thẻ số liệu từ dashboard/summary,
 * bảng trạng thái sensor và danh sách cảnh báo gần đây. Dữ liệu chạy trên
 * {@link com.coldstorage.client.api.FakeDashboardApi} ở F2.
 */
public final class DashboardView {
    private static final DateTimeFormatter TIME_FMT =
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.systemDefault());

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

        FlowPane stats = new FlowPane(12, 12,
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
        Label alertsHint = new Label("Hiển thị các cảnh báo chưa xử lý mới nhất. Nhấn đúp vào một dòng sensor ở bảng dưới để xem chi tiết.");
        alertsHint.getStyleClass().add("muted");
        alertsHint.setWrapText(true);

        Label tableTitle = new Label("Trạng thái cảm biến hiện tại");
        tableTitle.getStyleClass().add("h2");

        VBox alertsCard = new VBox(10, alertsTitle, alertsHint, recentAlerts);
        alertsCard.getStyleClass().add("card");
        alertsCard.setPadding(new Insets(16));

        VBox content = new VBox(14, header, alertsCard, tableTitle, table);
        content.setPadding(new Insets(20));
        content.getStyleClass().add("screen");
        VBox.setVgrow(table, Priority.ALWAYS);

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("screen");

        root = new VBox(stats, scroll);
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
        box.setPrefWidth(255);
        return box;
    }

    @SuppressWarnings("unchecked")
    private void buildTable() {
        TableColumn<Sensor, String> idCol = new TableColumn<>("Mã sensor");
        idCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().id()));
        TableColumn<Sensor, String> nameCol = new TableColumn<>("Tên sensor");
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name()));
        TableColumn<Sensor, String> locCol = new TableColumn<>("Khu vực kho");
        locCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().location()));
        TableColumn<Sensor, String> tempCol = new TableColumn<>("Nhiệt độ hiện tại");
        tempCol.setCellValueFactory(d -> new SimpleStringProperty(formatReading(d.getValue())));
        TableColumn<Sensor, String> humCol = new TableColumn<>("Độ ẩm hiện tại");
        humCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().latestReading() == null
            ? "-- %" : "%.1f %%".formatted(d.getValue().latestReading().humidity())));
        TableColumn<Sensor, String> statusCol = new TableColumn<>("Trạng thái");
        statusCol.setCellValueFactory(d -> new SimpleStringProperty(statusText(d.getValue())));
        TableColumn<Sensor, String> seenCol = new TableColumn<>("Thời gian cập nhật gần nhất");
        seenCol.setCellValueFactory(d -> new SimpleStringProperty(
            d.getValue().lastSeenAt() == null ? "--" : TIME_FMT.format(d.getValue().lastSeenAt())));
        TableColumn<Sensor, String> alertsCol = new TableColumn<>("Cảnh báo đang mở");
        alertsCol.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().activeAlertCount())));
        idCol.setPrefWidth(110);
        nameCol.setPrefWidth(220);
        locCol.setPrefWidth(200);
        tempCol.setPrefWidth(150);
        humCol.setPrefWidth(130);
        statusCol.setPrefWidth(160);
        seenCol.setPrefWidth(190);
        alertsCol.setPrefWidth(140);
        table.getColumns().setAll(idCol, nameCol, locCol, tempCol, humCol, statusCol, seenCol, alertsCol);
        table.setPlaceholder(new Label("Chưa có dữ liệu cảm biến"));
    }

    public VBox getRoot() {
        return root;
    }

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
            offlineSub.setText(s.sensorsOffline() > 0 ? "vượt ngưỡng mất tín hiệu" : "không có sensor mất tín hiệu");
            alertsValue.setText(String.valueOf(s.activeAlerts()));

            var page = api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 50);
            currentAlerts = page.items();
            long warnings = currentAlerts.stream()
                .filter(a -> a.status() != Alert.Status.RESOLVED && a.severity() == Alert.Severity.WARNING).count();
            alertsSub.setText(s.criticalAlerts() + " CRITICAL • " + warnings + " WARNING");

            sensorRows.setAll(sensors);
            renderRecentAlerts();
            statusLine.setText("WebSocket: Đã kết nối | Cập nhật: "
                + (s.updatedAt() == null ? "--" : TIME_FMT.format(s.updatedAt())));
        } catch (Exception ex) {
            statusLine.setText("Lỗi tải dữ liệu: " + ex.getMessage());
        }
    }

    /** Cập nhật một dòng sensor theo sự kiện reading.new, không tải lại toàn bộ bảng. */
    public void onReading(RealtimeEvents.ReadingNew ev) {
        for (int i = 0; i < sensorRows.size(); i++) {
            Sensor s = sensorRows.get(i);
            if (s.id().equals(ev.sensorId())) {
                sensorRows.set(i, s.withLatestReading(ev.toReading()));
                table.refresh();
                break;
            }
        }
        statusLine.setText("WebSocket: Đã kết nối | Cập nhật: " + TIME_FMT.format(Instant.now()));
    }

    public void onAlertUpdated() {
        refresh();
    }

    private void renderRecentAlerts() {
        recentAlerts.getChildren().clear();
        if (currentAlerts.isEmpty()) {
            Label empty = new Label("Không có cảnh báo đang mở.");
            empty.getStyleClass().add("muted");
            recentAlerts.getChildren().add(empty);
            return;
        }
        for (Alert a : currentAlerts.stream().limit(3).toList()) {
            String ack = a.status() == Alert.Status.ACTIVE ? "Chưa ACK" : "Đã ACK";
            Label sev = new Label(a.severity().name());
            sev.getStyleClass().add(a.severity() == Alert.Severity.CRITICAL ? "badge-critical" : "badge-warning");
            Label text = new Label("%s %s — %s • %s • %s".formatted(
                a.severity().name(), a.type(), a.message(),
                a.raisedAt() == null ? "--" : TIME_FMT.format(a.raisedAt()), ack));
            text.setWrapText(true);
            HBox row = new HBox(10, sev, text);
            recentAlerts.getChildren().add(row);
        }
    }

    private String formatReading(Sensor s) {
        if (s.latestReading() == null) {
            return "-- °C";
        }
        double t = s.latestReading().temperature();
        String suffix = "";
        if (t > s.threshold().maxTemp()) {
            suffix = " (Vượt)";
        } else if (t < s.threshold().minTemp()) {
            suffix = " (Thấp)";
        }
        return "%.1f °C%s".formatted(t, suffix);
    }

    private String statusText(Sensor s) {
        String base = s.status() == Sensor.Status.ONLINE ? "Online" : "Offline";
        if (s.latestReading() != null && s.latestReading().doorOpen()) {
            return base + " • Cửa mở";
        }
        return base;
    }
}

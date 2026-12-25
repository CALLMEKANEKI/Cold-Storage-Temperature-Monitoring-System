package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class DashboardView {
    private final DashboardApi api;
    private final FlowPane cards = new FlowPane(12, 12);
    private final Label summary = new Label();
    private final VBox root;

    public DashboardView(DashboardApi api) {
        this.api = api;
        Label title = new Label("Tổng quan hệ thống"); title.getStyleClass().add("h1");
        summary.getStyleClass().add("muted");
        cards.setPadding(new Insets(12));
        Button refresh = new Button("Làm mới");
        refresh.setOnAction(e -> refresh());
        root = new VBox(12, title, summary, refresh, new ScrollPane(cards));
        root.setPadding(new Insets(20)); root.getStyleClass().add("screen");
    }

    public VBox getRoot() { return root; }

    public void refresh() {
        try {
            var s = api.summary();
            summary.setText("Tổng: %d sensor • Online: %d • Offline: %d • Cảnh báo đang mở: %d (CRITICAL: %d) • Cập nhật: %s"
                .formatted(s.sensorsTotal(), s.sensorsOnline(), s.sensorsOffline(), s.activeAlerts(), s.criticalAlerts(), s.updatedAt()));
            cards.getChildren().clear();
            for (Sensor sen : api.sensors()) cards.getChildren().add(card(sen));
        } catch (Exception ex) { summary.setText("Lỗi tải dữ liệu: " + ex.getMessage()); }
    }

    public void onReading(RealtimeEvents.ReadingNew ev) { refresh(); }

    private VBox card(Sensor s) {
        String temp = s.latestReading() == null ? "--" : "%.1f°C".formatted(s.latestReading().temperature());
        String hum = s.latestReading() == null ? "--" : "%.1f%%".formatted(s.latestReading().humidity());
        Label status = new Label(s.status().name() + (s.latestReading() != null && s.latestReading().doorOpen() ? " • Cửa mở" : ""));
        status.getStyleClass().add(s.status() == Sensor.Status.ONLINE ? "ok" : "bad");
        VBox box = new VBox(6, new Label(s.id()), new Label(s.name()), status,
            new Label("Nhiệt độ: " + temp), new Label("Độ ẩm: " + hum),
            new Label("Vị trí: " + s.location()),
            new Label("Cảnh báo đang mở: " + s.activeAlertCount()));
        box.getStyleClass().add("card"); box.setPadding(new Insets(14)); box.setPrefWidth(260);
        return box;
    }
}

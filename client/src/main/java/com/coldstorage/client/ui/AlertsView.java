package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.*;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public final class AlertsView {
    private final DashboardApi api;
    private final ListView<String> list = new ListView<>();
    private final Label status = new Label();
    private final VBox root;
    private java.util.List<com.coldstorage.client.model.Alert> current = java.util.List.of();

    public AlertsView(DashboardApi api) {
        this.api = api;
        Button refresh = new Button("Làm mới"); refresh.setOnAction(e -> refresh());
        Button ack = new Button("Xác nhận đã xử lý (ack)");
        ack.setOnAction(e -> {
            String sel = list.getSelectionModel().getSelectedItem(); if (sel == null) return;
            try {
                long id = Long.parseLong(sel.split(" ")[0].replace("#", ""));
                api.acknowledge(id); refresh(); status.setText("Đã ack cảnh báo #" + id);
            } catch (Exception ex) { status.setText("Lỗi ack: " + ex.getMessage()); }
        });
        HBox bar = new HBox(10, refresh, ack);
        root = new VBox(12, new Label("Quản lý cảnh báo"), bar, status, list);
        root.setPadding(new Insets(20)); root.getStyleClass().add("screen");
        VBox.setVgrow(list, Priority.ALWAYS);
    }

    public VBox getRoot() { return root; }

    public void refresh() {
        try {
            var page = api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 50);
            current = page.items(); list.getItems().clear();
            current.forEach(a -> list.getItems().add("#%d [%s/%s] %s — %s (%s)".formatted(a.id(), a.type(), a.severity(), a.sensorId(), a.message(), a.status())));
            status.setText(current.size() + " cảnh báo đang mở");
        } catch (Exception ex) { status.setText("Lỗi: " + ex.getMessage()); }
    }
}

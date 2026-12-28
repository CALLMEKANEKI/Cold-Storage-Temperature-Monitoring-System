package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.Alert;
import com.coldstorage.client.model.DashboardSummary;
import com.coldstorage.client.model.RealtimeEvents;
import com.coldstorage.client.model.Sensor;
import com.coldstorage.client.model.Threshold;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.RotateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** Màn 02 - Tổng quan: 4 thẻ KPI, cảnh báo gần đây và lưới thẻ cảm biến co giãn hết chiều ngang. */
public final class DashboardView {
    private static final double CRITICAL_MARGIN = 5.0;
    private final DashboardApi api;
    private final DashboardLogic logic = DashboardLogic.create();
    private final AtomicLong requestSeq = new AtomicLong();
    private final GridPane sensorGrid = new GridPane();
    private final Map<String, SensorCard> cardCache = new LinkedHashMap<>();
    private final List<Sensor> renderedSensors = new ArrayList<>();
    private int currentCols = 0;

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
    private final Button refreshBtn = new Button("Làm mới");
    private final SVGPath refreshIcon = new SVGPath();
    private final RotateTransition refreshSpin = new RotateTransition(Duration.millis(750), refreshIcon);
    private final VBox root;
    private BooleanSupplier isActive = () -> true;
    private Consumer<String> onSensorSelected = id -> {};

    public DashboardView(DashboardApi api) {
        this.api = api;

        Label title = new Label("Tổng quan hệ thống");
        title.getStyleClass().add("h1");
        title.setMinWidth(Region.USE_PREF_SIZE);
        statusLine.getStyleClass().add("muted");
        statusLine.setWrapText(true);

        refreshIcon.setContent(
            "M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8"
            + "c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6"
            + "s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z");
        refreshIcon.getStyleClass().add("btn-icon");
        refreshIcon.setScaleX(0.75);
        refreshIcon.setScaleY(0.75);
        refreshSpin.setByAngle(360);
        refreshSpin.setCycleCount(Animation.INDEFINITE);
        refreshSpin.setInterpolator(Interpolator.LINEAR);

        refreshBtn.setGraphic(refreshIcon);
        refreshBtn.setGraphicTextGap(8);
        refreshBtn.getStyleClass().add("primary");
        refreshBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshBtn.setOnAction(e -> refresh());
        UiMotion.installPressFeedback(refreshBtn);

        HBox header = new HBox(14, title, statusLine, refreshBtn);
        header.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(statusLine, Priority.ALWAYS);

        HBox stats = new HBox(14,
            statCard("Tổng số cảm biến", totalValue, totalSub),
            statCard("Sensor Online", onlineValue, onlineSub),
            statCard("Sensor Offline", offlineValue, offlineSub),
            statCard("Cảnh báo đang mở", alertsValue, alertsSub));
        UiMotion.staggerCards(stats.getChildren());

        Label alertsTitle = new Label("Cảnh báo gần đây");
        alertsTitle.getStyleClass().add("h2");
        Label alertsHint = new Label("Các cảnh báo đang mở mới nhất. Nhấn vào thẻ cảm biến bên dưới để xem chi tiết.");
        alertsHint.getStyleClass().add("muted");
        alertsHint.setWrapText(true);
        VBox alertsCard = new VBox(10, alertsTitle, alertsHint, recentAlerts);
        alertsCard.getStyleClass().add("card");
        alertsCard.setPadding(new Insets(16));

        Label gridTitle = new Label("Trạng thái cảm biến hiện tại");
        gridTitle.getStyleClass().add("h2");
        Label gridHint = new Label("Hiển thị nhiệt độ, vị trí trong khoảng ngưỡng min–max và trạng thái kết nối.");
        gridHint.getStyleClass().add("muted");

        sensorGrid.setHgap(12);
        sensorGrid.setVgap(12);
        sensorGrid.setMaxWidth(Double.MAX_VALUE);
        sensorGrid.widthProperty().addListener((o, oldW, newW) -> relayoutSensorGrid(newW.doubleValue()));

        VBox gridSection = new VBox(10, gridTitle, gridHint, sensorGrid);
        VBox.setVgrow(sensorGrid, Priority.ALWAYS);

        VBox content = new VBox(16, header, stats, alertsCard, gridSection);
        content.setPadding(new Insets(22));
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

    public VBox getRoot() {
        return root;
    }

    public void setIsActive(BooleanSupplier active) {
        isActive = active == null ? () -> true : active;
    }

    public void setOnSensorSelected(Consumer<String> handler) {
        onSensorSelected = handler == null ? id -> {} : handler;
    }

    /** B2: gọi API bất đồng bộ; khóa nút Làm mới và xoay icon khi đang tải. */
    public void refresh() {
        long seq = requestSeq.incrementAndGet();
        setRefreshing(true);
        api.summary().thenCombine(api.sensors(), (s, sensors) ->
            api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 50)
                .thenApply(page -> new Snapshot(s, sensors, page.items())))
            .thenCompose(future -> future)
            .whenComplete((snapshot, ex) -> Platform.runLater(() -> {
                if (seq == requestSeq.get()) {
                    setRefreshing(false);
                }
                if (!isActive.getAsBoolean() || seq != requestSeq.get()) {
                    return;
                }
                if (ex != null) {
                    statusLine.setText(DashboardLogic.errorMessage("Lỗi tải dữ liệu", ex));
                    return;
                }
                renderSnapshot(snapshot);
            }));
    }

    private void setRefreshing(boolean loading) {
        refreshBtn.setDisable(loading);
        if (loading) {
            if (refreshSpin.getStatus() != Animation.Status.RUNNING) {
                refreshSpin.play();
            }
        } else {
            refreshSpin.stop();
            refreshIcon.setRotate(0);
        }
    }

    private void renderSnapshot(Snapshot snapshot) {
        DashboardSummary s = snapshot.summary();
        List<Sensor> sensors = snapshot.sensors();
        List<Alert> openAlerts = snapshot.alerts();
        logic.applySnapshot(s, sensors, openAlerts);
        updateSummaryCards(s, sensors, openAlerts);
        renderSensorCards(logic.sensors());
        renderRecentAlerts(logic.recentAlerts());
        statusLine.setText(logic.statusText());
    }

    private void updateSummaryCards(DashboardSummary s, List<Sensor> sensors, List<Alert> openAlerts) {
        long zones = sensors.stream().map(Sensor::location).distinct().count();
        double pct = s.sensorsTotal() == 0 ? 0 : (100.0 * s.sensorsOnline() / s.sensorsTotal());

        totalValue.setText(String.valueOf(s.sensorsTotal()));
        totalSub.setText(zones + " khu vực kho");
        onlineValue.setText(String.valueOf(s.sensorsOnline()));
        onlineSub.setText("%.0f%% hoạt động".formatted(pct));
        offlineValue.setText(String.valueOf(s.sensorsOffline()));
        offlineSub.setText(s.sensorsOffline() > 0
            ? "Mất tín hiệu kết nối" : "Không có sensor mất tín hiệu");
        alertsValue.setText(String.valueOf(s.activeAlerts()));

        long warnings = openAlerts.stream()
            .filter(a -> a.status() != Alert.Status.RESOLVED
                && a.severity() == Alert.Severity.WARNING)
            .count();
        alertsSub.setText(s.criticalAlerts() + " CRITICAL • " + warnings + " WARNING");
    }

    private void renderSensorCards(List<Sensor> sensors) {
        renderedSensors.clear();
        renderedSensors.addAll(sensors);
        if (sensors.isEmpty()) {
            cardCache.clear();
            sensorGrid.getChildren().clear();
            sensorGrid.getColumnConstraints().clear();
            Label empty = new Label("Chưa có dữ liệu cảm biến.");
            empty.getStyleClass().add("muted");
            sensorGrid.add(empty, 0, 0);
            return;
        }
        boolean listChanged = cardCache.size() != sensors.size()
            || sensors.stream().anyMatch(s -> !cardCache.containsKey(s.id()));
        if (listChanged) {
            cardCache.clear();
            for (Sensor s : sensors) {
                SensorCard card = new SensorCard(s.id());
                card.update(s);
                cardCache.put(s.id(), card);
            }
            relayoutSensorGrid(sensorGrid.getWidth() > 0 ? sensorGrid.getWidth() : 1000);
        } else {
            for (Sensor s : sensors) {
                cardCache.get(s.id()).update(s);
            }
        }
    }

    private void relayoutSensorGrid(double width) {
        if (renderedSensors.isEmpty() || width <= 0) {
            return;
        }
        int cols = width >= 1220 ? 5 : (width >= 900 ? 4 : (width >= 660 ? 3 : (width >= 430 ? 2 : 1)));
        if (cols == currentCols && !sensorGrid.getChildren().isEmpty()) {
            return;
        }
        currentCols = cols;
        sensorGrid.getChildren().clear();
        sensorGrid.getColumnConstraints().clear();
        for (int i = 0; i < cols; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / cols);
            cc.setHgrow(Priority.ALWAYS);
            sensorGrid.getColumnConstraints().add(cc);
        }
        for (int i = 0; i < renderedSensors.size(); i++) {
            SensorCard card = cardCache.get(renderedSensors.get(i).id());
            if (card != null) {
                sensorGrid.add(card.node, i % cols, i / cols);
                GridPane.setHgrow(card.node, Priority.ALWAYS);
            }
        }
    }

    public void onReading(RealtimeEvents.ReadingNew ev) {
        if (!isActive.getAsBoolean()) {
            return;
        }
        boolean changed = logic.applyReading(ev, Instant.now());
        if (!changed) {
            return;
        }
        for (Sensor s : logic.sensors()) {
            if (s.id().equals(ev.sensorId()) && cardCache.containsKey(s.id())) {
                cardCache.get(s.id()).update(s);
                break;
            }
        }
        statusLine.setText(logic.statusText());
    }

    public void onSensorStatus(RealtimeEvents.SensorStatus ev) {
        if (!isActive.getAsBoolean()) {
            return;
        }
        logic.applyStatus(ev, Instant.now());
        renderSensorCards(logic.sensors());
        statusLine.setText(logic.statusText());
    }

    public void onAlertUpdated() {
        refresh();
    }

    public void setFakeRealtime(boolean fake) {
        logic.setFakeRealtime(fake);
        statusLine.setText(logic.statusText());
    }

    private void renderRecentAlerts(List<Alert> openAlerts) {
        recentAlerts.getChildren().clear();
        if (openAlerts.isEmpty()) {
            Label empty = new Label("Không có cảnh báo đang mở.");
            empty.getStyleClass().add("muted");
            recentAlerts.getChildren().add(empty);
            return;
        }
        for (Alert a : openAlerts.stream().limit(3).toList()) {
            Label sev = new Label(a.severity().name());
            sev.getStyleClass().addAll("badge",
                a.severity() == Alert.Severity.CRITICAL ? "badge-critical" : "badge-warning");
            sev.setMinWidth(Region.USE_PREF_SIZE);
            Label type = new Label(a.type().name());
            type.getStyleClass().add("muted");
            type.setMinWidth(Region.USE_PREF_SIZE);
            String ack = a.status() == Alert.Status.ACTIVE ? "Chưa ACK" : "Đã ACK";
            Label text = new Label("%s — %s • %s • %s".formatted(
                a.message(), a.sensorId(), UiFormat.time(a.raisedAt()), ack));
            text.setWrapText(true);
            HBox row = new HBox(10, sev, type, text);
            row.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(text, Priority.ALWAYS);
            recentAlerts.getChildren().add(row);
        }
    }

    /** Thẻ cảm biến hiển thị đầy đủ nhiệt độ lớn, độ ẩm, giờ cập nhật, thanh nhiệt kế và trạng thái Offline. */
    private final class SensorCard {
        private final VBox node = new VBox(8);
        private final Label idLabel = new Label();
        private final Label statusBadge = new Label();
        private final Label doorBadge = new Label("CỬA MỞ");
        private final Label alertBadge = new Label();
        private final Label nameLabel = new Label();
        private final Label locationLabel = new Label();
        private final Label tempLabel = new Label("-- °C");
        private final Label humidityLabel = new Label();
        private final Label updatedLabel = new Label();
        private final ThermometerBar thermoBar = new ThermometerBar();
        private final Label minScaleLabel = new Label();
        private final Label maxScaleLabel = new Label();

        SensorCard(String sensorId) {
            idLabel.getStyleClass().add("sensor-id");
            idLabel.setMinWidth(Region.USE_PREF_SIZE);
            nameLabel.getStyleClass().add("sensor-name");
            nameLabel.setWrapText(true);
            locationLabel.getStyleClass().add("sensor-meta");
            locationLabel.setWrapText(true);

            tempLabel.getStyleClass().add("sensor-temp-lg");
            tempLabel.setMinWidth(Region.USE_PREF_SIZE);
            humidityLabel.getStyleClass().add("sensor-meta");
            humidityLabel.setMinWidth(Region.USE_PREF_SIZE);
            updatedLabel.getStyleClass().add("sensor-meta");
            updatedLabel.setMinWidth(Region.USE_PREF_SIZE);
            minScaleLabel.getStyleClass().add("thermo-scale");
            minScaleLabel.setMinWidth(Region.USE_PREF_SIZE);
            maxScaleLabel.getStyleClass().add("thermo-scale");
            maxScaleLabel.setMinWidth(Region.USE_PREF_SIZE);

            statusBadge.setMinWidth(Region.USE_PREF_SIZE);
            alertBadge.setMinWidth(Region.USE_PREF_SIZE);
            doorBadge.getStyleClass().addAll("badge", "badge-door");
            doorBadge.setMinWidth(Region.USE_PREF_SIZE);

            Region topSpacer = new Region();
            HBox.setHgrow(topSpacer, Priority.ALWAYS);
            HBox topRow = new HBox(6, idLabel, topSpacer, doorBadge, alertBadge, statusBadge);
            topRow.setAlignment(Pos.CENTER_LEFT);

            Region midSpacer = new Region();
            HBox.setHgrow(midSpacer, Priority.ALWAYS);
            HBox tempRow = new HBox(8, tempLabel, midSpacer, humidityLabel);
            tempRow.setAlignment(Pos.BASELINE_LEFT);

            Region scaleSpacer = new Region();
            HBox.setHgrow(scaleSpacer, Priority.ALWAYS);
            HBox scaleRow = new HBox(minScaleLabel, scaleSpacer, maxScaleLabel);

            node.getChildren().setAll(topRow, nameLabel, locationLabel, tempRow, updatedLabel, thermoBar, scaleRow);
            node.getStyleClass().add("sensor-card");
            node.setPadding(new Insets(16));
            node.setMinWidth(210);
            node.setMaxWidth(Double.MAX_VALUE);
            node.setOnMouseClicked(e -> onSensorSelected.accept(sensorId));
            UiMotion.installPressFeedback(node);
        }

        void update(Sensor s) {
            idLabel.setText(s.id());
            nameLabel.setText(s.name());
            locationLabel.setText(s.location());

            boolean offline = s.status() == Sensor.Status.OFFLINE;
            boolean hasReading = s.latestReading() != null;
            double temp = hasReading ? s.latestReading().temperature() : 0;
            Threshold t = s.threshold();

            String severity = "normal";
            if (offline) {
                severity = "offline";
            } else if (hasReading && t != null) {
                if (temp <= t.minTemp() - CRITICAL_MARGIN || temp >= t.maxTemp() + CRITICAL_MARGIN) {
                    severity = "critical";
                } else if (temp < t.minTemp() || temp > t.maxTemp()) {
                    severity = "warning";
                }
            }

            node.getStyleClass().setAll("sensor-card");
            tempLabel.getStyleClass().setAll("sensor-temp-lg");
            if ("offline".equals(severity)) {
                node.getStyleClass().add("sensor-card-offline");
                tempLabel.getStyleClass().add("sensor-temp-offline");
            } else if ("critical".equals(severity)) {
                node.getStyleClass().add("sensor-card-critical");
                tempLabel.getStyleClass().add("sensor-temp-critical");
            } else if ("warning".equals(severity)) {
                node.getStyleClass().add("sensor-card-warning");
                tempLabel.getStyleClass().add("sensor-temp-warning");
            }

            statusBadge.setText(offline ? "OFFLINE" : "ONLINE");
            statusBadge.getStyleClass().setAll("badge", offline ? "badge-offline" : "badge-online");

            boolean doorOpen = !offline && hasReading && s.latestReading().doorOpen();
            doorBadge.setVisible(doorOpen);
            doorBadge.setManaged(doorOpen);

            boolean hasAlerts = s.activeAlertCount() > 0;
            alertBadge.setVisible(hasAlerts);
            alertBadge.setManaged(hasAlerts);
            if (hasAlerts) {
                alertBadge.setText(s.activeAlertCount() + " CB");
                alertBadge.getStyleClass().setAll("badge",
                    "critical".equals(severity) ? "badge-critical" : "badge-warning");
            }

            tempLabel.setText(hasReading ? UiFormat.temp(temp) : "-- °C");
            humidityLabel.setText(offline ? "Mất tín hiệu" : "Độ ẩm: " + DashboardLogic.formatHumidity(s));
            updatedLabel.setText("Cập nhật: " + UiFormat.time(s.lastSeenAt()));

            if (t != null) {
                minScaleLabel.setText("Min " + UiFormat.temp(t.minTemp()));
                maxScaleLabel.setText("Max " + UiFormat.temp(t.maxTemp()));
                thermoBar.update(t.minTemp(), t.maxTemp(), hasReading ? temp : null, severity);
            } else {
                minScaleLabel.setText("Min --");
                maxScaleLabel.setText("Max --");
                thermoBar.update(-25, -15, null, severity);
            }
        }
    }

    /** Thanh nhiệt kế hiển thị vùng an toàn [min, max] và vị trí nhiệt độ hiện tại. */
    private static final class ThermometerBar extends Pane {
        private final Region track = new Region();
        private final Region safeZone = new Region();
        private final Region marker = new Region();
        private double minRatio = 0.25;
        private double maxRatio = 0.75;
        private Double markerRatio = 0.5;

        ThermometerBar() {
            track.getStyleClass().add("thermo-track");
            safeZone.getStyleClass().add("thermo-safe");
            marker.getStyleClass().add("thermo-marker");
            getChildren().addAll(track, safeZone, marker);
            setMinHeight(14);
            setPrefHeight(14);
            setMaxHeight(14);
        }

        void update(double minTemp, double maxTemp, Double currentTemp, String severity) {
            double span = Math.max(1.0, maxTemp - minTemp);
            double margin = Math.max(4.0, span * 0.5);
            double lo = minTemp - margin;
            double hi = maxTemp + margin;
            double total = hi - lo;
            this.minRatio = clamp((minTemp - lo) / total);
            this.maxRatio = clamp((maxTemp - lo) / total);
            this.markerRatio = currentTemp == null ? null : clamp((currentTemp - lo) / total);

            marker.setVisible(markerRatio != null);
            marker.getStyleClass().setAll("thermo-marker");
            if ("offline".equals(severity)) {
                marker.getStyleClass().add("thermo-marker-offline");
            } else if ("critical".equals(severity)) {
                marker.getStyleClass().add("thermo-marker-critical");
            } else if ("warning".equals(severity)) {
                marker.getStyleClass().add("thermo-marker-warning");
            }
            requestLayout();
        }

        @Override
        protected void layoutChildren() {
            double w = getWidth();
            double trackY = 2;
            double trackH = 10;
            track.resizeRelocate(0, trackY, w, trackH);
            double sx = w * minRatio;
            double sw = Math.max(4, w * (maxRatio - minRatio));
            safeZone.resizeRelocate(sx, trackY, sw, trackH);
            if (markerRatio != null) {
                double mx = clampPx(w * markerRatio - 7, 0, Math.max(0, w - 14));
                marker.resizeRelocate(mx, 0, 14, 14);
            }
        }

        private static double clamp(double v) {
            return Math.max(0.0, Math.min(1.0, v));
        }

        private static double clampPx(double v, double lo, double hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }

    private record Snapshot(DashboardSummary summary, List<Sensor> sensors, List<Alert> alerts) {}
}

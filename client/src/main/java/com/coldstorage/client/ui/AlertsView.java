package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.model.Alert;
import com.coldstorage.client.model.Sensor;
import com.coldstorage.client.model.User;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Màn 05 - Quản lý cảnh báo (Stitch 05): thẻ tổng, bộ lọc 2 hàng rõ ràng, bảng + panel chi tiết. */
public final class AlertsView {
    private final DashboardApi api;
    private final boolean canAck;
    private final ComboBox<String> statusBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả", "Chưa ACK", "Đã ACK"));
    private final ComboBox<String> severityBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả mức độ", "CRITICAL", "WARNING"));
    private final ComboBox<String> typeBox = new ComboBox<>(FXCollections.observableArrayList("Tất cả loại", "HIGH_TEMP", "LOW_TEMP", "SENSOR_OFFLINE", "DATA_ANOMALY",
        "HUMIDITY_HIGH", "HUMIDITY_LOW", "DOOR_OPEN"));
    private final ComboBox<String> sensorBox = new ComboBox<>();
    private final TableView<Alert> table = new TableView<>();
    private final Label status = new Label();
    private final Label detailTitle = new Label("Chưa chọn cảnh báo");
    private final Label detailBody = new Label("Chọn một dòng trong bảng để xem chi tiết tại đây.");
    private final Button ackBtn = new Button("Xác nhận đã xử lý (ACK)");
    private final Label statTotal = new Label("-");
    private final Label statCritical = new Label("-");
    private final Label statWarning = new Label("-");
    private final Label statOffline = new Label("-");
    private final VBox root;
    private final AtomicLong requestSeq = new AtomicLong();
    private List<Alert> allOpen = List.of();
    private Alert selected;

    public AlertsView(DashboardApi api, User user) {
        this.api = api;
        this.canAck = user.role() == User.Role.ADMIN;
        statusBox.setValue("Tất cả");
        severityBox.setValue("Tất cả mức độ");
        typeBox.setValue("Tất cả loại");
        sensorBox.setPrefWidth(200);

        Label title = new Label("Quản lý cảnh báo");
        title.getStyleClass().add("h1");
        Label subtitle = new Label("Theo dõi, lọc và xác nhận (ACK) các cảnh báo đang mở. Chỉ ADMIN mới ACK được.");
        subtitle.getStyleClass().add("muted");

        HBox stats = new HBox(12,
            statCard("Tổng cảnh báo đang mở", statTotal),
            statCard("CRITICAL", statCritical),
            statCard("WARNING", statWarning),
            statCard("Sensor Offline", statOffline));
        stats.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

        buildTable();
        table.getSelectionModel().selectedItemProperty().addListener((o, oldV, newV) -> showDetail(newV));

        Button apply = new Button("Áp dụng bộ lọc");
        apply.getStyleClass().add("primary");
        apply.setOnAction(e -> refresh());
        UiMotion.installPressFeedback(apply);
        Button reset = new Button("Đặt lại bộ lọc");
        reset.setOnAction(e -> {
            statusBox.setValue("Tất cả");
            severityBox.setValue("Tất cả mức độ");
            typeBox.setValue("Tất cả loại");
            sensorBox.setValue("Tất cả cảm biến");
            refresh();
        });
        UiMotion.installPressFeedback(reset);

        FlowPane filters = new FlowPane(10, 10);
        filters.setAlignment(Pos.BOTTOM_LEFT);
        HBox filterButtons = new HBox(10, apply, reset);
        filterButtons.setAlignment(Pos.BOTTOM_LEFT);
        filters.getChildren().addAll(
            field("Trạng thái ACK", statusBox),
            field("Mức độ (Severity)", severityBox),
            field("Loại cảnh báo", typeBox),
            field("Cảm biến", sensorBox),
            filterButtons);

        ackBtn.getStyleClass().add("primary");
        ackBtn.setMaxWidth(Double.MAX_VALUE);
        ackBtn.setOnAction(e -> acknowledge());
        UiMotion.installPressFeedback(ackBtn);

        detailTitle.getStyleClass().add("h2");
        detailBody.setWrapText(true);
        detailBody.getStyleClass().add("detail-text");
        javafx.scene.layout.Region detailSpacer = new javafx.scene.layout.Region();
        VBox.setVgrow(detailSpacer, Priority.ALWAYS);
        VBox detailCard = new VBox(12, new Label("CHI TIẾT CẢNH BÁO"), detailTitle, detailBody, detailSpacer, ackBtn);
        detailCard.getStyleClass().add("card");
        detailCard.setPadding(new Insets(18));
        detailCard.setPrefWidth(360);
        detailCard.setMinWidth(320);
        detailCard.setMaxHeight(Double.MAX_VALUE);

        VBox tableCard = new VBox(12, filters, status, table);
        tableCard.getStyleClass().add("card");
        tableCard.setPadding(new Insets(18));
        tableCard.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(table, Priority.ALWAYS);

        HBox bottom = new HBox(14, tableCard, detailCard);
        HBox.setHgrow(tableCard, Priority.ALWAYS);
        VBox.setVgrow(bottom, Priority.ALWAYS);

        root = new VBox(14, title, subtitle, stats, bottom);
        root.setPadding(new Insets(22));
        root.getStyleClass().add("screen");
    }

    private VBox field(String caption, ComboBox<String> box) {
        box.setPrefWidth(185);
        Label l = new Label(caption);
        l.getStyleClass().add("field-label");
        return new VBox(6, l, box);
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
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.getColumns().setAll(
            col("Mã", a -> "#" + a.id(), 75, true),
            col("Thời gian", a -> UiFormat.time(a.raisedAt()), 175, false),
            col("Cảm biến", Alert::sensorId, 100, false),
            severityColumn(),
            col("Loại cảnh báo", a -> a.type().name(), 150, false),
            col("Mô tả sự cố", Alert::message, 280, false),
            ackStatusColumn());
        table.setPlaceholder(new Label("Không có cảnh báo phù hợp bộ lọc."));
    }

    private TableColumn<Alert, String> severityColumn() {
        TableColumn<Alert, String> c = new TableColumn<>("Mức độ");
        c.setPrefWidth(120);
        c.setMinWidth(120);
        c.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().severity().name()));
        c.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(item);
                badge.setMinWidth(Region.USE_PREF_SIZE);
                badge.getStyleClass().addAll("badge",
                    "CRITICAL".equals(item) ? "badge-critical" : "badge-warning");
                setGraphic(badge);
                setText(null);
            }
        });
        return c;
    }

    private TableColumn<Alert, String> ackStatusColumn() {
        TableColumn<Alert, String> c = new TableColumn<>("Trạng thái");
        c.setPrefWidth(120);
        c.setMinWidth(120);
        c.setCellValueFactory(d -> new SimpleStringProperty(
            d.getValue().status() == Alert.Status.ACTIVE ? "Chưa ACK" : d.getValue().status().name()));
        c.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label badge = new Label(item);
                badge.setMinWidth(Region.USE_PREF_SIZE);
                badge.getStyleClass().addAll("badge",
                    "Chưa ACK".equals(item) ? "badge-warning" : "badge-ack");
                setGraphic(badge);
                setText(null);
            }
        });
        return c;
    }

    private TableColumn<Alert, String> col(String title, java.util.function.Function<Alert, String> fn, double w, boolean numeric) {
        TableColumn<Alert, String> c = new TableColumn<>(title);
        c.setCellValueFactory(d -> new SimpleStringProperty(fn.apply(d.getValue())));
        c.setPrefWidth(w);
        if (numeric) {
            c.getStyleClass().add("num-col");
        }
        return c;
    }

    public VBox getRoot() {
        return root;
    }

    public void refresh() {
        long seq = requestSeq.incrementAndGet();
        api.sensors().thenCombine(
            api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 100),
            (sensors, page) -> new RefreshData(sensors, page.items()))
            .whenComplete((data, ex) -> Platform.runLater(() -> {
                if (seq != requestSeq.get()) {
                    return;
                }
                if (ex != null) {
                    status.setText("Lỗi: " + messageOf(ex));
                    return;
                }
                applyData(data);
            }));
    }

    private void applyData(RefreshData data) {
        String currentSensor = sensorBox.getValue();
        sensorBox.getItems().setAll(FXCollections.observableArrayList("Tất cả cảm biến"));
        data.sensors().forEach(s -> sensorBox.getItems().add(s.id()));
        sensorBox.setValue(currentSensor != null && sensorBox.getItems().contains(currentSensor)
            ? currentSensor : "Tất cả cảm biến");

        List<Alert> open = data.alerts();
        allOpen = open;
        statTotal.setText(String.valueOf(open.size()));
        statCritical.setText(String.valueOf(open.stream()
            .filter(a -> a.severity() == Alert.Severity.CRITICAL).count()));
        statWarning.setText(String.valueOf(open.stream()
            .filter(a -> a.severity() == Alert.Severity.WARNING).count()));
        statOffline.setText(String.valueOf(open.stream()
            .filter(a -> a.type() == Alert.Type.SENSOR_OFFLINE).count()));

        String st = statusBox.getValue();
        String sev = severityBox.getValue();
        String ty = typeBox.getValue();
        String sid = sensorBox.getValue();
        List<Alert> filtered = open.stream()
            .filter(a -> st == null || st.equals("Tất cả")
                || (st.equals("Chưa ACK") && a.status() == Alert.Status.ACTIVE)
                || (st.equals("Đã ACK") && a.status() == Alert.Status.ACKNOWLEDGED))
            .filter(a -> sev == null || sev.equals("Tất cả mức độ") || a.severity().name().equals(sev))
            .filter(a -> ty == null || ty.equals("Tất cả loại") || a.type().name().equals(ty))
            .filter(a -> sid == null || sid.equals("Tất cả cảm biến") || a.sensorId().equals(sid))
            .toList();
        table.setItems(FXCollections.observableArrayList(filtered));
        status.setText("Danh sách cảnh báo (%d kết quả)".formatted(filtered.size()));
        if (selected != null) {
            filtered.stream().filter(a -> a.id() == selected.id()).findFirst()
                .ifPresentOrElse(a -> table.getSelectionModel().select(a),
                    () -> selectFirstOrClear(filtered));
        } else {
            selectFirstOrClear(filtered);
        }
    }

    private void selectFirstOrClear(List<Alert> filtered) {
        if (!filtered.isEmpty()) {
            table.getSelectionModel().selectFirst();
        } else {
            selected = null;
            showDetail(null);
        }
    }

    private void showDetail(Alert a) {
        selected = a;
        if (a == null) {
            detailTitle.setText("Chưa chọn cảnh báo");
            detailBody.setText("Chọn một dòng trong bảng để xem chi tiết tại đây.");
            ackBtn.setDisable(true);
            return;
        }
        detailTitle.setText("#" + a.id() + " • " + a.type());
        String extra = a.acknowledgedBy() == null ? ""
            : "\nĐã ACK bởi: " + a.acknowledgedBy() + " lúc " + UiFormat.time(a.acknowledgedAt());
        detailBody.setText(
              "Mức độ: " + a.severity() + "\n"
            + "Cảm biến: " + a.sensorId() + "\n"
            + "Giá trị đo: " + (a.value() == null ? "--" : UiFormat.temp(a.value())) + "\n"
            + "Ngưỡng: " + (a.threshold() == null ? "--" : UiFormat.temp(a.threshold())) + "\n"
            + "Thời gian tạo: " + UiFormat.time(a.raisedAt()) + "\n"
            + "Trạng thái xử lý: " + (a.status() == Alert.Status.ACTIVE ? "Chưa xác nhận (Open)" : a.status().name()) + "\n"
            + "Mô tả: " + a.message() + extra);
        ackBtn.setDisable(!canAck || a.status() != Alert.Status.ACTIVE);
        ackBtn.setText(a.status() != Alert.Status.ACTIVE ? "Đã xử lý"
            : canAck ? "Xác nhận đã xử lý (ACK)" : "Chỉ ADMIN mới ACK được");
    }

    private void acknowledge() {
        Alert a = table.getSelectionModel().getSelectedItem();
        if (a == null || !canAck) {
            return;
        }
        long id = a.id();
        ackBtn.setDisable(true);
        api.acknowledge(id).whenComplete((updated, ex) -> Platform.runLater(() -> {
            if (ex != null) {
                status.setText("Lỗi ACK: " + messageOf(ex));
                ackBtn.setDisable(false);
                return;
            }
            status.setText("Đã ACK cảnh báo #" + id);
            refresh();
        }));
    }

    private String messageOf(Throwable ex) {
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        String msg = cause.getMessage() == null ? cause.toString() : cause.getMessage();
        if (msg.startsWith("HTTP 403")) {
            return "bạn không có quyền xác nhận cảnh báo (chỉ ADMIN).";
        }
        if (msg.startsWith("HTTP 401")) {
            return "phiên đăng nhập đã hết hạn, hãy đăng nhập lại.";
        }
        return msg;
    }

    private record RefreshData(List<Sensor> sensors, List<Alert> alerts) {}
}

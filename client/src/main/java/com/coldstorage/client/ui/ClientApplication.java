package com.coldstorage.client.ui;

import com.coldstorage.client.api.*;
import com.coldstorage.client.config.*;
import com.coldstorage.client.model.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

public final class ClientApplication extends Application {
    private DashboardApi api;
    private final ClientPreferences prefs = new ClientPreferences();
    private final ExecutorService bg = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "client-io"); t.setDaemon(true); return t;
    });

    public static void main(String[] args) { launch(args); }

    @Override public void start(Stage stage) {
        stage.setTitle("Cold Storage Monitoring — Desktop Client");
        stage.setMinWidth(1100); stage.setMinHeight(700);
        showLogin(stage);
        stage.show();
    }
    @Override public void stop() { bg.shutdownNow(); if (api != null) api.close(); }

    private void showLogin(Stage stage) {
        LoginView login = new LoginView(prefs, (view, address, useFake, username, password) -> {
            bg.submit(() -> {
                try {
                    prefs.saveServerAddress(address); prefs.saveUseFakeData(useFake);
                    DashboardApi newApi = useFake ? new FakeDashboardApi() : new HttpDashboardApi(address);
                    LoginResponse res = newApi.login(username, password);
                    Platform.runLater(() -> {
                        if (api != null) api.close();
                        api = newApi;
                        showMain(stage, res.user());
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> view.showError(friendly(ex)));
                }
            });
        });
        Scene scene = new Scene(new BorderPane(login.getRoot()), 1100, 750);
        applyCss(scene); stage.setScene(scene);
    }

    private String friendly(Exception ex) {
        String m = ex.getMessage();
        if (m == null || m.isBlank()) return "Đăng nhập thất bại. Vui lòng thử lại.";
        return m.contains("401") || m.toLowerCase().contains("unauthorized")
            ? "Tên đăng nhập hoặc mật khẩu không chính xác. Vui lòng thử lại."
            : "Không đăng nhập được: " + m;
    }

    private record NavItem(String label, ToggleButton button) {}

    private void showMain(Stage stage, User user) {
        DashboardView dashboard = new DashboardView(api);
        SensorDetailView detail = new SensorDetailView(api);
        HistoryView history = new HistoryView(api);
        AlertsView alerts = new AlertsView(api);
        ThresholdView threshold = new ThresholdView(api, user);

        StackPane content = new StackPane(dashboard.getRoot());
        content.getStyleClass().add("screen");

        ToggleGroup nav = new ToggleGroup();
        java.util.function.Consumer<Node> show = node -> {
            content.getChildren().setAll(node);
            if (node == dashboard.getRoot()) dashboard.refresh();
            else if (node == detail.getRoot()) detail.load();
            else if (node == history.getRoot()) history.load();
            else if (node == alerts.getRoot()) alerts.refresh();
            else if (node == threshold.getRoot()) threshold.load();
        };
        java.util.List<NavItem> items = new java.util.ArrayList<>();
        java.util.function.BiFunction<String, Node, NavItem> navItem = (label, node) -> {
            ToggleButton b = new ToggleButton(label);
            b.setToggleGroup(nav); b.setMaxWidth(Double.MAX_VALUE); b.setAlignment(Pos.CENTER_LEFT);
            b.getStyleClass().add("nav-btn");
            b.setOnAction(e -> show.accept(node));
            NavItem it = new NavItem(label, b); items.add(it); return it;
        };
        navItem.apply("Tổng quan", dashboard.getRoot());
        navItem.apply("Chi tiết cảm biến", detail.getRoot());
        navItem.apply("Lịch sử số đo", history.getRoot());
        navItem.apply("Cảnh báo", alerts.getRoot());
        navItem.apply("Cấu hình ngưỡng", threshold.getRoot());
        items.get(0).button().setSelected(true);

        dashboard.setOnSensorSelected(id -> {
            detail.selectSensor(id);
            items.get(1).button().setSelected(true);
            show.accept(detail.getRoot());
        });

        Label brand = new Label("Giám sát Kho lạnh");
        brand.getStyleClass().add("sidebar-brand");
        Label brandSub = new Label("TCP → PostgreSQL → REST/WebSocket");
        brandSub.getStyleClass().add("sidebar-sub");
        brandSub.setWrapText(true);

        Label who = new Label(user.username() + "\n" + user.role());
        who.getStyleClass().add("sidebar-user");
        Button logout = new Button("Đăng xuất");
        logout.setMaxWidth(Double.MAX_VALUE);
        logout.setOnAction(e -> { if (api != null) api.close(); api = null; showLogin(stage); });

        VBox navBox = new VBox(6);
        items.forEach(it -> navBox.getChildren().add(it.button()));
        VBox sidebar = new VBox(14, brand, brandSub, navBox, who, logout);
        sidebar.setPadding(new Insets(18));
        sidebar.setPrefWidth(230);
        sidebar.getStyleClass().add("sidebar");
        VBox.setVgrow(navBox, Priority.ALWAYS);

        BorderPane root = new BorderPane(content, null, null, null, sidebar);
        Scene scene = new Scene(root, 1280, 800); applyCss(scene); stage.setScene(scene);

        api.setOnReadingNew(ev -> Platform.runLater(() -> dashboard.onReading(ev)));
        api.setOnSensorStatus(ev -> Platform.runLater(dashboard::refresh));
        api.setOnAlertRaised(a -> Platform.runLater(() -> { dashboard.refresh(); alerts.refresh(); }));
        api.setOnAlertUpdated(a -> Platform.runLater(() -> { dashboard.refresh(); alerts.refresh(); }));
        api.startRealtime(); dashboard.refresh();
    }

    private void applyCss(Scene scene) {
        var url = getClass().getResource("/com/coldstorage/client/ui/app.css");
        if (url != null) scene.getStylesheets().add(url.toExternalForm());
    }
}

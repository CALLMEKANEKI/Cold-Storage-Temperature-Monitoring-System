package com.coldstorage.client.ui;

import com.coldstorage.client.api.DashboardApi;
import com.coldstorage.client.api.FakeDashboardApi;
import com.coldstorage.client.api.HttpDashboardApi;
import com.coldstorage.client.config.ClientPreferences;
import com.coldstorage.client.config.ServerAddress;
import com.coldstorage.client.model.Alert;
import com.coldstorage.client.model.User;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;

public final class ClientApplication extends Application {
    private DashboardApi api;
    private final ClientPreferences prefs = new ClientPreferences();

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        stage.setTitle("Cold Storage Monitoring — Desktop Client");
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        showLogin(stage);
        stage.show();
    }

    @Override
    public void stop() {
        if (api != null) {
            api.close();
        }
    }

    private void showLogin(Stage stage) {
        LoginView login = new LoginView(prefs, (view, addresses, useFake, username, password) -> {
            // B1: một đường lưu địa chỉ duy nhất ở đây; LoginView chỉ parse ô host:port (có thể nhiều server dự phòng).
            prefs.saveServerAddresses(addresses);
            prefs.saveUseFakeData(useFake);
            DashboardApi newApi = useFake ? new FakeDashboardApi() : new HttpDashboardApi(addresses);
            newApi.login(username, password).whenComplete((res, ex) -> Platform.runLater(() -> {
                if (ex != null) {
                    view.showError(friendly(ex));
                    newApi.close();
                    return;
                }
                if (api != null) {
                    api.close();
                }
                api = newApi;
                showMain(stage, res.user(), useFake);
            }));
        });
        Scene scene = new Scene(new BorderPane(login.getRoot()), 1100, 750);
        applyCss(scene);
        stage.setScene(scene);
    }

    private String friendly(Throwable ex) {
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        String m = cause.getMessage();
        if (m == null || m.isBlank()) {
            return "Đăng nhập thất bại. Vui lòng thử lại.";
        }
        return m.contains("401") || m.toLowerCase().contains("unauthorized")
            ? "Tên đăng nhập hoặc mật khẩu không chính xác. Vui lòng thử lại."
            : "Không đăng nhập được: " + m;
    }

    private record NavItem(String label, ToggleButton button) {}

    private void showMain(Stage stage, User user, boolean useFake) {
        DashboardView dashboard = new DashboardView(api);
        SensorDetailView detail = new SensorDetailView(api);
        HistoryView history = new HistoryView(api);
        AlertsView alerts = new AlertsView(api, user);
        ThresholdView threshold = new ThresholdView(api, user);

        StackPane content = new StackPane(
            dashboard.getRoot(), detail.getRoot(), history.getRoot(), alerts.getRoot(), threshold.getRoot());
        content.getStyleClass().add("screen");
        // Thông báo đẩy (toast) góc trên phải màn hình nội dung khi có cảnh báo mới.
        VBox toasts = new VBox(8);
        toasts.setAlignment(Pos.TOP_RIGHT);
        toasts.setPickOnBounds(false);
        toasts.setPadding(new Insets(16));
        toasts.setMaxSize(javafx.scene.layout.Region.USE_PREF_SIZE, javafx.scene.layout.Region.USE_PREF_SIZE);
        StackPane.setAlignment(toasts, Pos.TOP_RIGHT);
        content.getChildren().add(toasts);
        for (Node screen : content.getChildren()) {
            if (screen == toasts) {
                continue;
            }
            boolean isDash = screen == dashboard.getRoot();
            screen.setVisible(isDash);
            screen.setManaged(isDash);
        }
        // B2: tham chiếu màn hình hiện tại để bỏ qua kết quả API trễ nếu đã logout / chuyển màn.
        final Node[] activeScreen = {dashboard.getRoot()};

        javafx.scene.layout.Region navIndicator = new javafx.scene.layout.Region();
        navIndicator.getStyleClass().add("nav-indicator");
        navIndicator.setManaged(false);
        navIndicator.setMouseTransparent(true);
        navIndicator.setVisible(false);

        ToggleGroup nav = new ToggleGroup();
        java.util.List<NavItem> items = new java.util.ArrayList<>();
        java.util.function.Consumer<Node> show = node -> {
            if (activeScreen[0] == node) {
                return;
            }
            Node prev = activeScreen[0];
            if (prev != null) {
                prev.setVisible(false);
                prev.setManaged(false);
            }
            activeScreen[0] = node;
            node.setVisible(true);
            node.setManaged(true);
            node.toFront();
            // Màn hình có nền đặc: giữ lớp thông báo đẩy luôn nằm trên.
            toasts.toFront();
            UiMotion.enterScreen(node);

            if (nav.getSelectedToggle() instanceof ToggleButton selectedBtn) {
                UiMotion.slideIndicator(navIndicator, selectedBtn, true);
            }
            if (node == dashboard.getRoot()) dashboard.refresh();
            else if (node == detail.getRoot()) detail.load();
            else if (node == history.getRoot()) history.load();
            else if (node == alerts.getRoot()) alerts.refresh();
            else if (node == threshold.getRoot()) threshold.load();
        };
        java.util.function.BiFunction<String, Node, NavItem> navItem = (label, node) -> {
            ToggleButton b = new ToggleButton(label);
            b.setToggleGroup(nav);
            b.setMaxWidth(Double.MAX_VALUE);
            b.setAlignment(Pos.CENTER_LEFT);
            b.getStyleClass().add("nav-btn");
            b.setGraphic(navIcon(label));
            b.setOnAction(e -> {
                if (!b.isSelected()) {
                    b.setSelected(true);
                    return;
                }
                show.accept(node);
            });
            NavItem it = new NavItem(label, b);
            items.add(it);
            return it;
        };
        navItem.apply("Tổng quan", dashboard.getRoot());
        navItem.apply("Chi tiết cảm biến", detail.getRoot());
        navItem.apply("Lịch sử số đo", history.getRoot());
        NavItem alertsNav = navItem.apply("Cảnh báo", alerts.getRoot());
        navItem.apply("Cấu hình ngưỡng", threshold.getRoot());
        items.get(0).button().setSelected(true);

        // Chấm đỏ + số cảnh báo chưa xác nhận trên mục "Cảnh báo".
        AlertBadgeModel badge = new AlertBadgeModel();
        javafx.scene.shape.Circle redDot = new javafx.scene.shape.Circle(5);
        redDot.getStyleClass().add("nav-alert-dot");
        redDot.setMouseTransparent(true);
        redDot.setVisible(false);
        StackPane.setAlignment(redDot, Pos.TOP_RIGHT);
        alertsNav.button().setGraphic(new StackPane(navIcon("Cảnh báo"), redDot));
        Runnable renderBadge = () -> {
            int n = badge.count();
            redDot.setVisible(n > 0);
            alertsNav.button().setText(n > 0 ? "Cảnh báo (" + n + ")" : "Cảnh báo");
            if (n > 0) {
                if (!alertsNav.button().getStyleClass().contains("nav-btn-alert")) {
                    alertsNav.button().getStyleClass().add("nav-btn-alert");
                }
            } else {
                alertsNav.button().getStyleClass().remove("nav-btn-alert");
            }
        };
        java.util.function.Consumer<Alert> pushToast = a -> {
            Label title = new Label((a.severity() == Alert.Severity.CRITICAL ? "NGHIÊM TRỌNG · " : "Cảnh báo · ")
                + a.sensorId());
            title.getStyleClass().add("toast-title");
            Label body = new Label(a.message() == null ? a.type().name() : a.message());
            body.getStyleClass().add("toast-body");
            body.setWrapText(true);
            VBox toast = new VBox(2, title, body);
            toast.getStyleClass().addAll("toast", a.severity() == Alert.Severity.CRITICAL ? "toast-critical" : "toast-warning");
            toast.setMaxWidth(340);
            toast.setOnMouseClicked(e -> {
                toasts.getChildren().remove(toast);
                alertsNav.button().setSelected(true);
                show.accept(alerts.getRoot());
            });
            toasts.getChildren().add(0, toast);
            while (toasts.getChildren().size() > 3) {
                toasts.getChildren().remove(toasts.getChildren().size() - 1);
            }
            javafx.animation.PauseTransition hide = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(8));
            hide.setOnFinished(e -> toasts.getChildren().remove(toast));
            hide.play();
        };
        Runnable reloadBadge = () -> api.alerts("ACTIVE", null, null, null, null, 1, 100)
            .thenAccept(page -> Platform.runLater(() -> {
                if (api != null) {
                    badge.replace(page.items());
                    renderBadge.run();
                }
            }));

        dashboard.setIsActive(() -> activeScreen[0] == dashboard.getRoot() && api != null);
        dashboard.setOnSensorSelected(id -> {
            detail.selectSensor(id);
            items.get(1).button().setSelected(true);
            show.accept(detail.getRoot());
        });

        Label brand = new Label("Giám sát Kho lạnh");
        brand.getStyleClass().add("sidebar-brand");

        String initial = user.username() == null || user.username().isBlank()
            ? "?" : user.username().substring(0, 1).toUpperCase();
        Label avatar = new Label(initial);
        avatar.getStyleClass().add("avatar-circle");
        Label accName = new Label(user.username());
        accName.getStyleClass().add("account-name");
        Label accRole = new Label(user.role() == User.Role.ADMIN ? "Quản trị viên" : "Người xem");
        accRole.getStyleClass().add("account-role");
        VBox accText = new VBox(2, accName, accRole);
        accText.setAlignment(Pos.CENTER_LEFT);
        HBox accHeader = new HBox(10, avatar, accText);
        accHeader.setAlignment(Pos.CENTER_LEFT);

        Label connStatus = new Label(useFake ? "● Realtime giả lập" : "● Đang kết nối realtime...");
        connStatus.getStyleClass().addAll("conn-badge", useFake ? "conn-ok" : "conn-warn");
        connStatus.setWrapText(true);
        connStatus.setMaxWidth(Double.MAX_VALUE);

        Button logout = new Button("Đăng xuất");
        logout.getStyleClass().add("sidebar-logout");
        logout.setMaxWidth(Double.MAX_VALUE);
        logout.setOnAction(e -> {
            activeScreen[0] = null;
            if (api != null) {
                api.close();
            }
            api = null;
            showLogin(stage);
        });
        UiMotion.installPressFeedback(logout);

        VBox accountBox = new VBox(10, accHeader, logout);
        accountBox.getStyleClass().add("account-box");

        VBox navBox = new VBox(8);
        items.forEach(it -> {
            UiMotion.installPressFeedback(it.button());
            navBox.getChildren().add(it.button());
        });
        StackPane navContainer = new StackPane(navIndicator, navBox);
        StackPane.setAlignment(navContainer, Pos.TOP_LEFT);
        VBox sidebar = new VBox(16, brand, navContainer, connStatus, accountBox);
        sidebar.setPadding(new Insets(20));
        sidebar.setPrefWidth(280);
        sidebar.setMinWidth(280);
        sidebar.setMaxWidth(280);
        sidebar.getStyleClass().add("sidebar");
        VBox.setVgrow(navContainer, Priority.ALWAYS);

        BorderPane root = new BorderPane(content, null, null, null, sidebar);
        Scene scene = new Scene(root, 1280, 800);
        applyCss(scene);
        stage.setScene(scene);
        Platform.runLater(() -> UiMotion.slideIndicator(navIndicator, items.get(0).button(), false));
        navBox.widthProperty().addListener((o, a, b) -> {
            if (nav.getSelectedToggle() instanceof ToggleButton selectedBtn) {
                UiMotion.slideIndicator(navIndicator, selectedBtn, false);
            }
        });

        api.setOnReadingNew(ev -> Platform.runLater(() -> {
            dashboard.onReading(ev);
            detail.onRealtimeReading(ev);
        }));
        api.setOnSensorStatus(ev -> Platform.runLater(() -> dashboard.onSensorStatus(ev)));
        api.setOnAlertRaised(a -> Platform.runLater(() -> {
            if (badge.onRaised(a)) {
                pushToast.accept(a);
            }
            renderBadge.run();
            dashboard.refresh();
            alerts.refresh();
        }));
        api.setOnAlertUpdated(a -> Platform.runLater(() -> {
            badge.onUpdated(a);
            renderBadge.run();
            dashboard.refresh();
            alerts.refresh();
        }));
        api.setOnConnectionStatus(connected -> Platform.runLater(() -> {
            if (connected) {
                String serverLabel = api == null ? "" : api.activeServerLabel();
                connStatus.setText("● Realtime đã kết nối" + (serverLabel.isEmpty() ? "" : "\n" + serverLabel));
                connStatus.getStyleClass().setAll("conn-badge", "conn-ok");
                dashboard.refresh();
                alerts.refresh();
                reloadBadge.run();
                if (activeScreen[0] == detail.getRoot()) {
                    detail.load();
                } else if (activeScreen[0] == history.getRoot()) {
                    history.load();
                }
            } else {
                connStatus.setText("● Mất kết nối — đang thử lại...");
                connStatus.getStyleClass().setAll("conn-badge", "conn-warn");
            }
        }));
        api.startRealtime();
        reloadBadge.run();
        dashboard.setFakeRealtime(useFake);
        dashboard.refresh();
    }

    private void applyCss(Scene scene) {
        var url = getClass().getResource("/com/coldstorage/client/ui/app.css");
        if (url != null) {
            scene.getStylesheets().add(url.toExternalForm());
        }
    }

    private SVGPath navIcon(String label) {
        SVGPath icon = new SVGPath();
        icon.getStyleClass().add("nav-icon");
        icon.setContent(switch (label) {
            case "Tổng quan" -> "M3 3h8v8H3V3zm10 0h8v8h-8V3zM3 13h8v8H3v-8zm10 0h8v8h-8v-8z";
            case "Chi tiết cảm biến" -> "M3 13h3l3-8 4 14 3-8h5";
            case "Lịch sử số đo" -> "M12 2a10 10 0 1 0 10 10A10 10 0 0 0 12 2zm1 11h-5v-2h3V6h2z";
            case "Cảnh báo" -> "M12 2a7 7 0 0 0-7 7v4l-2 3v1h18v-1l-2-3V9a7 7 0 0 0-7-7zm0 20a3 3 0 0 0 3-3H9a3 3 0 0 0 3 3z";
            default -> "M4 6h16v2H4zm0 5h16v2H4zm0 5h16v2H4z";
        });
        icon.setScaleX(0.8);
        icon.setScaleY(0.8);
        return icon;
    }
}

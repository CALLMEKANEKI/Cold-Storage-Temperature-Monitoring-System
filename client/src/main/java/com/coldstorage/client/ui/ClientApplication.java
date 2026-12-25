package com.coldstorage.client.ui;

import com.coldstorage.client.api.*;
import com.coldstorage.client.config.*;
import com.coldstorage.client.model.*;
import javafx.application.*;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

public final class ClientApplication extends Application {
    private DashboardApi api;
    private final ClientPreferences prefs = new ClientPreferences();

    public static void main(String[] args) { launch(args); }

    @Override public void start(Stage stage) {
        stage.setTitle("Cold Storage Monitoring — Desktop Client");
        showLogin(stage);
        stage.show();
    }
    @Override public void stop() { if (api != null) api.close(); }

    private void showLogin(Stage stage) {
        TextField serverField = new TextField(prefs.serverAddress().toString());
        serverField.setPromptText("localhost:8080");
        TextField userField = new TextField("admin");
        PasswordField passField = new PasswordField(); passField.setText("admin123");
        CheckBox fakeBox = new CheckBox("Dùng dữ liệu giả (không cần server)"); fakeBox.setSelected(prefs.useFakeData());
        Label error = new Label(); error.setWrapText(true); error.getStyleClass().add("error");
        Button loginBtn = new Button("Đăng nhập"); loginBtn.getStyleClass().add("primary"); loginBtn.setDefaultButton(true);
        serverField.disableProperty().bind(fakeBox.selectedProperty());
        loginBtn.setOnAction(e -> {
            try {
                ServerAddress addr = fakeBox.isSelected() ? ServerAddress.parse(ServerAddress.DEFAULT_TEXT) : ServerAddress.parse(serverField.getText());
                prefs.saveServerAddress(addr); prefs.saveUseFakeData(fakeBox.isSelected());
                if (api != null) api.close();
                api = fakeBox.isSelected() ? new FakeDashboardApi() : new HttpDashboardApi(addr);
                LoginResponse res = api.login(userField.getText(), passField.getText());
                showMain(stage, res.user());
            } catch (Exception ex) { error.setText(ex.getMessage()); }
        });
        VBox form = new VBox(10, new Label("Địa chỉ server"), serverField, fakeBox,
            new Label("Tài khoản"), userField, new Label("Mật khẩu"), passField, error, loginBtn);
        form.setPadding(new Insets(32)); form.getStyleClass().add("card");
        Label title = new Label("Cold Storage Monitor"); title.getStyleClass().add("title");
        VBox root = new VBox(16, title, new Label("Đăng nhập — nhập địa chỉ server trên máy khác khi demo 2 máy"), form);
        root.setAlignment(Pos.CENTER); root.setPadding(new Insets(40)); root.getStyleClass().add("screen");
        Scene scene = new Scene(root, 1100, 750);
        applyCss(scene); stage.setScene(scene);
    }

    private void showMain(Stage stage, User user) {
        DashboardView dashboard = new DashboardView(api);
        SensorDetailView detail = new SensorDetailView(api);
        HistoryView history = new HistoryView(api);
        AlertsView alerts = new AlertsView(api);
        ThresholdView threshold = new ThresholdView(api, user);
        TabPane tabs = new TabPane(
            new Tab("Tổng quan", dashboard.getRoot()), new Tab("Chi tiết cảm biến", detail.getRoot()),
            new Tab("Lịch sử số đo", history.getRoot()), new Tab("Cảnh báo", alerts.getRoot()),
            new Tab("Cấu hình ngưỡng", threshold.getRoot()));
        tabs.getTabs().forEach(t -> t.setClosable(false));
        Label header = new Label("Cold Storage Monitoring  •  " + user.username() + " (" + user.role() + ")");
        header.getStyleClass().add("header");
        Button logout = new Button("Đăng xuất"); logout.setOnAction(e -> { api.close(); showLogin(stage); });
        HBox top = new HBox(12, header, logout); top.setAlignment(Pos.CENTER_RIGHT); top.setPadding(new Insets(10));
        BorderPane root = new BorderPane(tabs, top, null, null, null);
        Scene scene = new Scene(root, 1280, 800); applyCss(scene); stage.setScene(scene);
        api.setOnReadingNew(ev -> Platform.runLater(() -> dashboard.onReading(ev)));
        api.setOnSensorStatus(ev -> Platform.runLater(() -> dashboard.refresh()));
        api.setOnAlertRaised(a -> Platform.runLater(() -> { dashboard.refresh(); alerts.refresh(); }));
        api.setOnAlertUpdated(a -> Platform.runLater(() -> alerts.refresh()));
        api.startRealtime(); dashboard.refresh();
    }

    private void applyCss(Scene scene) {
        var url = getClass().getResource("/com/coldstorage/client/ui/app.css");
        if (url != null) scene.getStylesheets().add(url.toExternalForm());
    }
}

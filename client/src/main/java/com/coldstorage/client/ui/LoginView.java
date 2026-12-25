package com.coldstorage.client.ui;

import com.coldstorage.client.config.ClientPreferences;
import com.coldstorage.client.config.ServerAddress;
import java.util.Optional;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Màn hình 01 - Đăng nhập (theo Stitch 01) + ô địa chỉ server cho demo 2 máy (quyết định F1).
 * Chỉ chứa view + validate cục bộ; việc gọi API do {@link ClientApplication} xử lý nền.
 */
public final class LoginView {
    public interface Handler {
        void onLogin(LoginView view, ServerAddress address, boolean useFake, String username, String password);
    }

    private final TextField serverField = new TextField();
    private final TextField userField = new TextField("admin");
    private final PasswordField passField = new PasswordField();
    private final CheckBox fakeBox = new CheckBox("Dùng dữ liệu giả (không cần server)");
    private final Label errorLabel = new Label();
    private final Button loginButton = new Button("Đăng nhập");
    private final VBox root;

    public LoginView(ClientPreferences prefs, Handler handler) {
        serverField.setText(prefs.serverAddress().toString());
        serverField.setPromptText("localhost:8080");
        passField.setText("admin123");
        fakeBox.setSelected(prefs.useFakeData());
        serverField.disableProperty().bind(fakeBox.selectedProperty());

        errorLabel.getStyleClass().add("error-banner");
        errorLabel.setWrapText(true);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        Label title = new Label("Hệ thống giám sát nhiệt độ kho lạnh");
        title.getStyleClass().add("title");
        Label subtitle = new Label("Đăng nhập hệ thống giám sát nội bộ (MVP)");
        subtitle.getStyleClass().add("muted");

        Label cardTitle = new Label("Đăng nhập tài khoản");
        cardTitle.getStyleClass().add("h1");

        loginButton.getStyleClass().add("primary");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setOnAction(e -> submit(handler));
        passField.setOnAction(e -> submit(handler));

        Label roleNote = new Label("Phân quyền MVP: ADMIN (Toàn quyền) • VIEWER (Chỉ xem)");
        roleNote.getStyleClass().add("muted");
        roleNote.setWrapText(true);

        VBox form = new VBox(10,
            cardTitle, errorLabel,
            fieldLabel("Địa chỉ server"), serverField, fakeBox,
            fieldLabel("Tên đăng nhập"), userField,
            fieldLabel("Mật khẩu"), passField,
            loginButton, roleNote);
        form.setPadding(new Insets(28));
        form.setPrefWidth(440);
        form.getStyleClass().add("card");

        root = new VBox(14, title, subtitle, form);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(40));
        root.getStyleClass().add("screen");
        VBox.setVgrow(form, Priority.NEVER);
    }

    private Label fieldLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("field-label");
        return label;
    }

    private void submit(Handler handler) {
        String username = userField.getText() == null ? "" : userField.getText().trim();
        String password = passField.getText() == null ? "" : passField.getText();
        Optional<String> error = validateLogin(username, password);
        if (error.isPresent()) {
            showError(error.get());
            return;
        }
        ServerAddress address;
        try {
            address = fakeBox.isSelected() ? ServerAddress.parse(ServerAddress.DEFAULT_TEXT)
                                           : ServerAddress.parse(serverField.getText());
        } catch (IllegalArgumentException ex) {
            showError(ex.getMessage());
            return;
        }
        clearError();
        setBusy(true);
        handler.onLogin(this, address, fakeBox.isSelected(), username, password);
    }

    public void showError(String message) {
        errorLabel.setText(message == null ? "Đăng nhập thất bại. Vui lòng thử lại." : message);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
        setBusy(false);
    }

    public void clearError() {
        errorLabel.setText("");
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    public void setBusy(boolean busy) {
        loginButton.setDisable(busy);
        loginButton.setText(busy ? "Đang đăng nhập..." : "Đăng nhập");
    }

    public VBox getRoot() {
        return root;
    }

    /** Validate cục bộ theo thông báo trong Stitch 01; trả rỗng nếu hợp lệ. */
    static Optional<String> validateLogin(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return Optional.of("Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.");
        }
        return Optional.empty();
    }
}

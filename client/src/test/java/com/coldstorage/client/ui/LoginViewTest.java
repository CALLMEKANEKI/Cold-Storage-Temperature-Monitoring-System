package com.coldstorage.client.ui;

import static org.junit.jupiter.api.Assertions.*;
import com.coldstorage.client.config.ServerAddress;
import org.junit.jupiter.api.Test;

class LoginViewTest {
    @Test
    void emptyCredentialsShowStitchValidationMessage() {
        assertTrue(LoginView.validateLogin("", "").isPresent());
        assertTrue(LoginView.validateLogin("  ", "x").isPresent());
        assertTrue(LoginView.validateLogin("admin", "").isPresent());
        assertTrue(LoginView.validateLogin(null, null).isPresent());
    }

    @Test
    void filledCredentialsPassLocalValidation() {
        assertTrue(LoginView.validateLogin("admin", "admin123").isEmpty());
    }

    @Test
    void backupServersAreParsedInPriorityOrder() {
        var list = LoginView.parseServerAddresses("10.0.0.1:8080,10.0.0.2:8081");
        assertEquals(2, list.size());
        assertEquals(8081, list.get(1).port());
    }

    @Test
    void serverAddressAlwaysParsedFromUserInput() {
        // B1: dù tick dữ liệu giả, địa chỉ người dùng nhập vẫn được parse đúng, không ghi đè thành localhost:8080.
        ServerAddress addr = LoginView.parseServerAddress("192.168.1.10:8080");
        assertEquals("192.168.1.10", addr.host());
        assertEquals(8080, addr.port());
        assertEquals("192.168.1.10:8080", addr.toString());
        assertThrows(IllegalArgumentException.class, () -> LoginView.parseServerAddress("wrong-address"));
    }
}

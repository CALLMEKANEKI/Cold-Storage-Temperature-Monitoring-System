package com.coldstorage.client.ui;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class LoginViewTest {
    @Test void emptyCredentialsShowStitchValidationMessage() {
        assertTrue(LoginView.validateLogin("", "").isPresent());
        assertTrue(LoginView.validateLogin("  ", "x").isPresent());
        assertTrue(LoginView.validateLogin("admin", "").isPresent());
        assertTrue(LoginView.validateLogin(null, null).isPresent());
    }

    @Test void filledCredentialsPassLocalValidation() {
        assertTrue(LoginView.validateLogin("admin", "admin123").isEmpty());
    }
}

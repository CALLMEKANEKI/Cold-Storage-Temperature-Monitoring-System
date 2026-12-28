package com.coldstorage.server.notify;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Gọi Telegram Bot API sendMessage. Thông báo lỗi không bao giờ chứa token. */
public final class HttpTelegramSender implements TelegramSender {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient client;
    private final URI endpoint;
    private final String chatId;

    public HttpTelegramSender(TelegramConfig config) {

        this.client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

        this.endpoint = URI.create(
            config.apiBase()
                + "/bot" + config.botToken()
                + "/sendMessage"
        );

        this.chatId = config.chatId();
    }

    @Override
    public void send(String text) throws IOException {

        String body = "chat_id=" + encode(chatId)
            + "&text=" + encode(text)
            + "&disable_web_page_preview=true";

        HttpRequest request = HttpRequest.newBuilder(endpoint)
            .timeout(REQUEST_TIMEOUT)
            .header(
                "Content-Type",
                "application/x-www-form-urlencoded; charset=UTF-8"
            )
            .POST(HttpRequest.BodyPublishers.ofString(
                body,
                StandardCharsets.UTF_8
            ))
            .build();

        try {

            HttpResponse<Void> response = client.send(
                request,
                HttpResponse.BodyHandlers.discarding()
            );

            if (response.statusCode() / 100 != 2) {

                throw new IOException(
                    "Telegram API returned HTTP "
                        + response.statusCode()
                );
            }

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            throw new IOException("Telegram request interrupted");

        } catch (IOException e) {

            // IOException của HttpClient có thể chứa URI (kèm token): chỉ giữ tên lỗi.
            if (e.getMessage() != null
                && e.getMessage().startsWith("Telegram API returned")) {

                throw e;
            }

            throw new IOException(
                "Telegram request failed: "
                    + e.getClass().getSimpleName()
            );
        }
    }

    private static String encode(String value) {

        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

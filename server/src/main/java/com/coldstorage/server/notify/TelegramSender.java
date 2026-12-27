package com.coldstorage.server.notify;

import java.io.IOException;

@FunctionalInterface
public interface TelegramSender {

    /** Gửi một tin nhắn văn bản; ném IOException khi gửi thất bại. */
    void send(String text) throws IOException;
}

package com.coldstorage.client.api;

import com.coldstorage.client.config.ServerAddress;
import com.coldstorage.client.model.Alert;
import com.coldstorage.client.model.DashboardSummary;
import com.coldstorage.client.model.LoginResponse;
import com.coldstorage.client.model.Page;
import com.coldstorage.client.model.ReadingHistory;
import com.coldstorage.client.model.RealtimeEvents;
import com.coldstorage.client.model.Sensor;
import com.coldstorage.client.model.ThresholdDetail;
import com.coldstorage.client.model.UpdateThresholdRequest;
import com.coldstorage.client.model.User;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Bản nối server thật: REST HttpClient.sendAsync + WebSocket ping 25s, reconnect backoff 1s..30s. */
public final class HttpDashboardApi implements DashboardApi {
    private final List<ServerAddress> addresses;
    private final java.util.concurrent.atomic.AtomicInteger activeIndex = new java.util.concurrent.atomic.AtomicInteger();
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private volatile String token;
    private volatile boolean running;
    private volatile WebSocket ws;
    private volatile ScheduledFuture<?> pingTask;
    private final AtomicLong backoffSeconds = new AtomicLong(1);
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean(false);
    private Consumer<RealtimeEvents.ReadingNew> onReading = e -> {};
    private Consumer<RealtimeEvents.SensorStatus> onStatus = e -> {};
    private Consumer<Alert> onRaised = e -> {};
    private Consumer<Alert> onUpdated = e -> {};
    private Consumer<Boolean> onConnectionStatus = connected -> {};

    public HttpDashboardApi(ServerAddress address) {
        this(List.of(address));
    }

    /** Danh sách server theo thứ tự ưu tiên; khi server đang dùng không kết nối được thì chuyển sang server kế tiếp. */
    public HttpDashboardApi(List<ServerAddress> addresses) {
        if (addresses == null || addresses.isEmpty()) {
            throw new IllegalArgumentException("Cần ít nhất một địa chỉ server");
        }
        this.addresses = List.copyOf(addresses);
    }

    private ServerAddress address() {
        return addresses.get(activeIndex.get());
    }

    @Override
    public String activeServerLabel() {
        return address().toString();
    }

    /** Chuyển sang server kế tiếp (vòng tròn) nếu failed vẫn là server đang dùng. Trả về true nếu có server khác để thử. */
    private boolean failOver(ServerAddress failed) {
        if (addresses.size() < 2) {
            return false;
        }
        int current = activeIndex.get();
        if (addresses.get(current).equals(failed)) {
            activeIndex.compareAndSet(current, (current + 1) % addresses.size());
        }
        return true;
    }

    /** Lỗi do không nối được tới server (khác với server trả mã lỗi HTTP). */
    static boolean isConnectionFailure(Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof java.io.IOException) {
                return true;
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        return false;
    }

    private <T> CompletableFuture<T> req(String method, String path, Object body, TypeReference<T> type) {
        return reqAttempt(method, path, body, type, 0);
    }

    private <T> CompletableFuture<T> reqAttempt(String method, String path, Object body, TypeReference<T> type, int attempt) {
        ServerAddress target = address();
        return send(target, method, path, body, type)
            .handle((java.util.function.BiFunction<T, Throwable, CompletableFuture<T>>) (value, error) -> {
                if (error == null) {
                    return CompletableFuture.completedFuture(value);
                }
                if (isConnectionFailure(error) && attempt + 1 < addresses.size() && failOver(target)) {
                    return reqAttempt(method, path, body, type, attempt + 1);
                }
                return CompletableFuture.<T>failedFuture(error);
            })
            .thenCompose(future -> future);
    }

    private <T> CompletableFuture<T> send(ServerAddress target, String method, String path, Object body,
                                          TypeReference<T> type) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(target.apiBaseUrl() + path))
                .header("Accept", "application/json");
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            if (body == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            }
            return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() >= 400) {
                        throw new IllegalStateException("HTTP " + response.statusCode()
                            + ": " + response.body());
                    }
                    if (type == null) {
                        return null;
                    }
                    try {
                        return mapper.readValue(response.body(), type);
                    } catch (Exception e) {
                        throw new IllegalStateException("Không parse được JSON: " + response.body(), e);
                    }
                });
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @Override
    public CompletableFuture<LoginResponse> login(String username, String password) {
        return req("POST", "/auth/login", Map.of("username", username, "password", password),
            new TypeReference<LoginResponse>() {})
            .thenApply(response -> {
                token = response.token();
                return response;
            });
    }

    @Override
    public CompletableFuture<User> me() {
        return req("GET", "/auth/me", null, new TypeReference<User>() {});
    }

    @Override
    public CompletableFuture<List<Sensor>> sensors() {
        return req("GET", "/sensors", null, new TypeReference<Page<Sensor>>() {})
            .thenApply(Page::items);
    }

    @Override
    public CompletableFuture<Sensor> sensor(String sensorId) {
        return req("GET", "/sensors/" + sensorId, null, new TypeReference<Sensor>() {});
    }

    @Override
    public CompletableFuture<ReadingHistory> readings(String sensorId, Instant from, Instant to, String interval) {
        return req("GET", "/sensors/" + sensorId + "/readings?from=" + from
            + "&to=" + to + "&interval=" + interval, null, new TypeReference<ReadingHistory>() {});
    }

    @Override
    public CompletableFuture<ThresholdDetail> threshold(String sensorId) {
        return req("GET", "/sensors/" + sensorId + "/threshold", null, new TypeReference<ThresholdDetail>() {});
    }

    @Override
    public CompletableFuture<ThresholdDetail> updateThreshold(String sensorId, UpdateThresholdRequest request) {
        try {
            request.validate();
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
        return req("PUT", "/sensors/" + sensorId + "/threshold", request,
            new TypeReference<ThresholdDetail>() {});
    }

    @Override
    public CompletableFuture<Page<Alert>> alerts(String status, String type, String sensorId,
                                                Instant from, Instant to, int page, int size) {
        return req("GET", alertsPath(status, type, sensorId, from, to, page, size),
            null, new TypeReference<Page<Alert>>() {});
    }

    /** Dựng đường dẫn GET /alerts với đủ bộ lọc theo docs/API.md; tham số null hoặc rỗng thì bỏ qua. */
    static String alertsPath(String status, String type, String sensorId,
                             Instant from, Instant to, int page, int size) {
        StringBuilder path = new StringBuilder("/alerts?page=").append(page).append("&size=").append(size);
        appendParam(path, "status", status);
        appendParam(path, "type", type);
        appendParam(path, "sensorId", sensorId);
        appendParam(path, "from", from == null ? null : from.toString());
        appendParam(path, "to", to == null ? null : to.toString());
        return path.toString();
    }

    private static void appendParam(StringBuilder path, String name, String value) {
        if (value != null && !value.isBlank()) {
            path.append('&').append(name).append('=')
                .append(java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Override
    public CompletableFuture<Alert> acknowledge(long alertId) {
        return req("POST", "/alerts/" + alertId + "/ack", null, new TypeReference<Alert>() {});
    }

    @Override
    public CompletableFuture<DashboardSummary> summary() {
        return req("GET", "/dashboard/summary", null, new TypeReference<DashboardSummary>() {});
    }

    @Override
    public void setOnReadingNew(Consumer<RealtimeEvents.ReadingNew> handler) {
        onReading = handler == null ? e -> {} : handler;
    }

    @Override
    public void setOnSensorStatus(Consumer<RealtimeEvents.SensorStatus> handler) {
        onStatus = handler == null ? e -> {} : handler;
    }

    @Override
    public void setOnAlertRaised(Consumer<Alert> handler) {
        onRaised = handler == null ? e -> {} : handler;
    }

    @Override
    public void setOnAlertUpdated(Consumer<Alert> handler) {
        onUpdated = handler == null ? e -> {} : handler;
    }

    @Override
    public void setOnConnectionStatus(Consumer<Boolean> handler) {
        onConnectionStatus = handler == null ? connected -> {} : handler;
    }

    @Override
    public void startRealtime() {
        running = true;
        backoffSeconds.set(1);
        reconnectScheduled.set(false);
        connect(0);
    }

    private void scheduleReconnect() {
        if (!running || !reconnectScheduled.compareAndSet(false, true)) {
            return;
        }
        cancelPing();
        onConnectionStatus.accept(false);
        long delay = backoffSeconds.getAndUpdate(cur -> Math.min(cur * 2, 30));
        connect(delay);
    }

    private void cancelPing() {
        ScheduledFuture<?> current = pingTask;
        if (current != null) {
            current.cancel(false);
            pingTask = null;
        }
    }

    private void connect(long delaySeconds) {
        if (!running) {
            return;
        }
        scheduler.schedule(() -> {
            if (!running) {
                return;
            }
            reconnectScheduled.set(false);
            ServerAddress socketTarget = address();
            HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(socketTarget.webSocketUri(token == null ? "" : token), new WebSocket.Listener() {
                    private final StringBuilder buffer = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
                        buffer.append(data);
                        if (last) {
                            handle(buffer.toString());
                            buffer.setLength(0);
                        }
                        return WebSocket.Listener.super.onText(socket, data, last);
                    }

                    @Override
                    public void onError(WebSocket socket, Throwable error) {
                        scheduleReconnect();
                    }

                    @Override
                    public CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
                        scheduleReconnect();
                        return WebSocket.Listener.super.onClose(socket, statusCode, reason);
                    }
                })
                .thenAccept(socket -> {
                    ws = socket;
                    backoffSeconds.set(1);
                    cancelPing();
                    pingTask = scheduler.scheduleAtFixedRate(() -> {
                        try {
                            socket.sendText("{\"action\":\"ping\"}", true);
                        } catch (Exception ignored) {
                            scheduleReconnect();
                        }
                    }, 25, 25, TimeUnit.SECONDS);
                    // Sau mỗi lần kết nối lại, đồng bộ trạng thái qua REST và thông báo UI (docs/API.md mục 4)
                    CompletableFuture.allOf(
                        sensors(),
                        alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 100)
                    ).whenComplete((v, err) -> onConnectionStatus.accept(true));
                })
                .exceptionally(error -> {
                    // Không nối được WebSocket: thử server dự phòng ở lần kết nối lại kế tiếp.
                    failOver(socketTarget);
                    scheduleReconnect();
                    return null;
                });
        }, delaySeconds, TimeUnit.SECONDS);
    }

    private void handle(String json) {
        try {
            var node = mapper.readTree(json);
            String event = node.path("event").asText();
            var data = node.path("data");
            switch (event) {
                case "reading.new" -> onReading.accept(mapper.treeToValue(data, RealtimeEvents.ReadingNew.class));
                case "sensor.status" -> onStatus.accept(mapper.treeToValue(data, RealtimeEvents.SensorStatus.class));
                case "alert.raised" -> onRaised.accept(mapper.treeToValue(data, Alert.class));
                case "alert.updated" -> onUpdated.accept(mapper.treeToValue(data, Alert.class));
                default -> { /* pong hoặc event không xác định */ }
            }
        } catch (Exception ignored) {
            // Bỏ qua frame sai định dạng, không làm chết kết nối
        }
    }

    @Override
    public void stopRealtime() {
        running = false;
        cancelPing();
        scheduler.shutdownNow();
        WebSocket current = ws;
        if (current != null) {
            current.sendClose(1000, "bye");
        }
    }
}

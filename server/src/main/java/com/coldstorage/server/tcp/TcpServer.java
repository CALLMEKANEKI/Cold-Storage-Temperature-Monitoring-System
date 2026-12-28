package com.coldstorage.server.tcp;

import com.coldstorage.server.alert.AlertService;
import com.coldstorage.server.realtime.NoOpRealtimePublisher;
import com.coldstorage.server.realtime.RealtimePublisher;
import com.coldstorage.server.repository.SensorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Clock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class TcpServer {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(TcpServer.class);

    /**
     * Mỗi sensor giữ một kết nối lâu dài và chiếm một worker suốt phiên,
     * nên giới hạn này chính là số sensor tối đa kết nối đồng thời.
     * Pool cố định 64 từng làm 36/100 sensor không AUTH được (xem docs/LOAD_TEST.md).
     */
    public static final int DEFAULT_MAX_CONNECTIONS = 256;

    private static final long ACCEPT_RETRY_DELAY_MS = 100;

    private final int port;
    private final int maxConnections;
    private final CountDownLatch started = new CountDownLatch(1);
    private volatile ServerSocket serverSocket;
    private volatile ThreadPoolExecutor workers;
    private final SensorRepository sensorRepository;

    private final ValidatedMessageHandler
        validatedMessageHandler;

    private final Clock clock;
    private final SessionRegistry sessionRegistry;

    public TcpServer(
        int port,
        SensorRepository sensorRepository,
        ValidatedMessageHandler validatedMessageHandler,
        Clock clock
    ) {

        this(
            port,
            sensorRepository,
            validatedMessageHandler,
            clock,
            AlertService.noop()
        );
    }

    public TcpServer(
        int port,
        SensorRepository sensorRepository,
        ValidatedMessageHandler validatedMessageHandler,
        Clock clock,
        AlertService alertService
    ) {

        this(
            port,
            sensorRepository,
            validatedMessageHandler,
            clock,
            alertService,
            new NoOpRealtimePublisher()
        );
    }

    public TcpServer(
        int port,
        SensorRepository sensorRepository,
        ValidatedMessageHandler validatedMessageHandler,
        Clock clock,
        AlertService alertService,
        RealtimePublisher publisher
    ) {

        this(
            port,
            sensorRepository,
            validatedMessageHandler,
            clock,
            alertService,
            publisher,
            DEFAULT_MAX_CONNECTIONS
        );
    }

    public TcpServer(
        int port,
        SensorRepository sensorRepository,
        ValidatedMessageHandler validatedMessageHandler,
        Clock clock,
        AlertService alertService,
        RealtimePublisher publisher,
        int maxConnections
    ) {

        if (maxConnections < 1) {

            throw new IllegalArgumentException(
                "maxConnections must be at least 1"
            );
        }

        this.port = port;
        this.maxConnections = maxConnections;
        this.sensorRepository = sensorRepository;
        this.validatedMessageHandler = validatedMessageHandler;
        this.clock = clock;

        this.sessionRegistry = new SessionRegistry(
            sensorRepository,
            alertService,
            publisher
        );
    }

    public void start() throws IOException {

        // Không có hàng đợi: khi đủ maxConnections worker, kết nối mới bị từ chối
        // ngay (đóng socket) thay vì nằm chờ trong hàng đợi cho tới khi hết hạn AUTH.
        ThreadPoolExecutor threadPool = new ThreadPoolExecutor(
            0,
            maxConnections,
            60,
            TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            new WorkerThreadFactory()
        );

        workers = threadPool;

        try (
            ServerSocket listener =
                new ServerSocket(port)
        ) {

            serverSocket = listener;
            started.countDown();

            LOGGER.info(
                "TCP Server started on port {} (max {} connections)",
                listener.getLocalPort(),
                maxConnections
            );

            while (!listener.isClosed()) {

                Socket clientSocket;

                try {

                    clientSocket = listener.accept();

                } catch (IOException e) {

                    if (listener.isClosed()) {
                        break;
                    }

                    // Lỗi tạm thời (ví dụ hết file descriptor) không được làm sập server.
                    LOGGER.warn("Accepting a TCP connection failed", e);

                    sleepQuietly(ACCEPT_RETRY_DELAY_MS);

                    continue;
                }

                dispatch(threadPool, clientSocket);
            }

        } finally {

            threadPool.shutdown();
        }
    }

    private void dispatch(
        ThreadPoolExecutor threadPool,
        Socket clientSocket
    ) {

        try {

            threadPool.execute(
                new ClientHandler(
                    clientSocket,
                    sensorRepository,
                    validatedMessageHandler,
                    clock,
                    sessionRegistry
                )
            );

        } catch (RejectedExecutionException e) {

            LOGGER.warn(
                "Rejecting connection from {}: server is at capacity ({} connections)",
                clientSocket.getRemoteSocketAddress(),
                maxConnections
            );

            closeQuietly(clientSocket);
        }
    }

    /** Chờ server mở cổng; dùng cho test và khi chạy với cổng 0. */
    public boolean awaitStarted(long timeout, TimeUnit unit)
        throws InterruptedException {

        return started.await(timeout, unit);
    }

    /** Cổng TCP đang lắng nghe thực tế (khác 0 sau khi đã start). */
    public int localPort() {

        ServerSocket listener = serverSocket;

        if (listener == null) {

            throw new IllegalStateException(
                "TCP server has not started"
            );
        }

        return listener.getLocalPort();
    }

    /** Số worker đang phục vụ (xấp xỉ số kết nối đang mở). */
    public int activeConnections() {

        ThreadPoolExecutor threadPool = workers;

        return threadPool == null
            ? 0
            : threadPool.getActiveCount();
    }

    /** Dừng nhận kết nối mới; start() sẽ trả về. */
    public void stop() {

        ServerSocket listener = serverSocket;

        if (listener != null) {

            try {

                listener.close();

            } catch (IOException e) {

                LOGGER.warn("Failed to close TCP server socket", e);
            }
        }
    }

    private static void closeQuietly(Socket socket) {

        try {

            socket.close();

        } catch (IOException e) {

            LOGGER.debug("Failed to close rejected socket", e);
        }
    }

    private static void sleepQuietly(long millis) {

        try {

            Thread.sleep(millis);

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();
        }
    }

    private static final class WorkerThreadFactory
        implements ThreadFactory {

        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {

            Thread thread = new Thread(
                runnable,
                "tcp-worker-" + counter.incrementAndGet()
            );

            thread.setDaemon(true);

            return thread;
        }
    }
}

package com.coldstorage.server.tcp;

import com.coldstorage.server.repository.SensorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TcpServer {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(TcpServer.class);

    private static final int THREAD_POOL_SIZE = 64;

    private final int port;
    private final SensorRepository sensorRepository;

    public TcpServer(
        int port,
        SensorRepository sensorRepository
    ) {
        this.port = port;
        this.sensorRepository = sensorRepository;
    }

    public void start() throws IOException {

        ExecutorService threadPool =
            Executors.newFixedThreadPool(THREAD_POOL_SIZE);

        try (ServerSocket serverSocket = new ServerSocket(port)) {

            LOGGER.info("TCP Server started on port {}", port);

            while (!serverSocket.isClosed()) {

                Socket clientSocket = serverSocket.accept();

                threadPool.execute(
                    new ClientHandler(
                        clientSocket,
                        sensorRepository
                    )
                );
            }

        } finally {
            threadPool.shutdown();
        }
    }
}

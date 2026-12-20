package com.coldstorage.server;

import com.coldstorage.server.repository.SensorRepository;
import com.coldstorage.server.tcp.TcpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;

import java.io.IOException;

public final class ServerApplication {

    private ServerApplication() {
    }

    public static void main(String[] args) throws IOException {

        String host = System.getenv()
            .getOrDefault("POSTGRES_HOST", "localhost");

        String dbPort = System.getenv()
            .getOrDefault("POSTGRES_PORT", "5432");

        String database = System.getenv()
            .getOrDefault("POSTGRES_DB", "coldstorage");

        String user = System.getenv()
            .getOrDefault("POSTGRES_USER", "coldstorage");

        String password = System.getenv("POSTGRES_PASSWORD");

        if (password == null || password.isBlank()) {
            throw new IllegalStateException(
                "POSTGRES_PASSWORD is required"
            );
        }

        String jdbcUrl = "jdbc:postgresql://"
            + host + ":" + dbPort + "/" + database;

        Flyway.configure()
            .dataSource(jdbcUrl, user, password)
            .locations("classpath:db/migration")
            .load()
            .migrate();

        HikariConfig config = new HikariConfig();

        config.setJdbcUrl(jdbcUrl);
        config.setUsername(user);
        config.setPassword(password);
        config.setPoolName("coldstorage-db");

        try (HikariDataSource dataSource =
                 new HikariDataSource(config)) {

            SensorRepository sensorRepository =
                new SensorRepository(dataSource);

            int tcpPort = Integer.parseInt(
                System.getenv().getOrDefault("TCP_PORT", "9000")
            );

            TcpServer tcpServer = new TcpServer(
                tcpPort, sensorRepository
            );

            tcpServer.start();
        }
    }
}

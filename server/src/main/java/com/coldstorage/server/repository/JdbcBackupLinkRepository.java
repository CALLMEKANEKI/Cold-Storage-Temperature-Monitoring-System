package com.coldstorage.server.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import javax.sql.DataSource;

public final class JdbcBackupLinkRepository implements BackupLinkRepository {

    private final DataSource dataSource;

    public JdbcBackupLinkRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    @Override
    public Optional<String> primaryOf(String sensorId) throws SQLException {
        try (
            Connection connection = dataSource.getConnection();
            PreparedStatement statement = connection.prepareStatement(
                "SELECT backup_of FROM sensors WHERE id = ?")
        ) {
            statement.setString(1, sensorId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.ofNullable(result.getString("backup_of"));
                }
                return Optional.empty();
            }
        }
    }

    @Override
    public boolean isOnline(String sensorId) throws SQLException {
        try (
            Connection connection = dataSource.getConnection();
            PreparedStatement statement = connection.prepareStatement(
                "SELECT status FROM sensors WHERE id = ?")
        ) {
            statement.setString(1, sensorId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && "ONLINE".equals(result.getString("status"));
            }
        }
    }
}

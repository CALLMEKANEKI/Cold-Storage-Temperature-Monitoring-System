package com.coldstorage.server.repository;

import java.sql.SQLException;
import java.util.Optional;

/** Quan hệ sensor dự phòng: sensor nào là bản dự phòng của sensor chính nào. */
public interface BackupLinkRepository {

    /** Sensor chính của sensorId nếu sensorId là sensor dự phòng; rỗng nếu là sensor thường. */
    Optional<String> primaryOf(String sensorId) throws SQLException;

    /** Sensor đang ONLINE (phiên TCP còn hiệu lực) hay không. */
    boolean isOnline(String sensorId) throws SQLException;

    /** Không có sensor dự phòng nào (dùng khi không cấu hình). */
    static BackupLinkRepository none() {
        return new BackupLinkRepository() {
            @Override
            public Optional<String> primaryOf(String sensorId) {
                return Optional.empty();
            }

            @Override
            public boolean isOnline(String sensorId) {
                return true;
            }
        };
    }
}

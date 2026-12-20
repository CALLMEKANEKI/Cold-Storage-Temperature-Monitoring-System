package com.coldstorage.server.repository;

import java.sql.SQLException;

@FunctionalInterface
public interface SensorAuthenticator {

    boolean authenticate(String sensorId, String token)
        throws SQLException;
}

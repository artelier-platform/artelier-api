package com.artelier.api.database;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class RlsPoliciesTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Test
    void buyersOnlySeeTheirOwnOrders() throws SQLException {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement sql = connection.createStatement()) {
            connection.setAutoCommit(false);
            String buyer = createUserWithOrder(sql);
            createUserWithOrder(sql);
            sql.execute("SET LOCAL ROLE artelier_app");

            assertThat(countOrders(sql)).isZero();

            sql.execute("SELECT set_config('app.user_id', '" + buyer + "', true)");
            sql.execute("SELECT set_config('app.role', 'BUYER', true)");
            assertThat(countOrders(sql)).isEqualTo(1);

            sql.execute("SELECT set_config('app.role', 'SYSTEM', true)");
            assertThat(countOrders(sql)).isEqualTo(2);

            connection.rollback();
        }
    }

    private String createUserWithOrder(Statement sql) throws SQLException {
        String userId;
        try (ResultSet result = sql.executeQuery(
                "INSERT INTO users (first_name, last_name) VALUES ('Ana', 'Ruiz') RETURNING id")) {
            result.next();
            userId = result.getString(1);
        }
        sql.execute("INSERT INTO orders (user_id, status, customer_email, subtotal, total, shipping_address) "
                + "VALUES ('" + userId + "', 'PAID', 'a@example.com', 1, 1, 'Calle 1')");
        return userId;
    }

    private int countOrders(Statement sql) throws SQLException {
        try (ResultSet result = sql.executeQuery("SELECT COUNT(*) FROM orders")) {
            result.next();
            return result.getInt(1);
        }
    }
}
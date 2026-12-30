package com.artelier.api.database;

import com.artelier.api.auth.entity.PasswordResetToken;
import com.artelier.api.auth.repository.PasswordResetTokenRepository;
import com.artelier.api.catalog.entity.Category;
import com.artelier.api.catalog.entity.Product;
import com.artelier.api.catalog.enums.StockType;
import com.artelier.api.catalog.repository.ProductRepository;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = {"spring.jpa.hibernate.ddl-auto=validate", "spring.flyway.enabled=true"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
// Sin transacción global: los hilos deben ver datos confirmados
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PostgresDatabaseTest {

    private static final String UNIQUE = "23505";
    private static final String CHECK = "23514";
    private static final String FOREIGN_KEY = "23503";
    private static final String FORBIDDEN = "42501";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan("com.artelier.api")
    @EnableJpaRepositories(basePackageClasses = {PasswordResetTokenRepository.class, ProductRepository.class})
    static class Config {
    }

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordResetTokenRepository repository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ProductRepository productRepository;

    private Connection connection;
    private Statement sql;

    @BeforeEach
    void open() throws SQLException {
        connection = connect();
        connection.setAutoCommit(false);
        sql = connection.createStatement();
    }

    @AfterEach
    void clean() throws SQLException {
        connection.rollback();
        connection.close();
        jdbc.update("DELETE FROM users");
    }

    // ================= Tokens de reset =================

    // ---------- Permisos y esquema ----------

    @Test
    void applicationRoleCanUseResetTokens() {
        User user = user("rls");

        assertThatCode(() -> tx().executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE artelier_app");
            jdbc.update("""
                    INSERT INTO password_reset_tokens (user_id, token_id, expires_at)
                    VALUES (?, ?, now() + interval '15 minutes')
                    """, user.getId(), UUID.randomUUID());
            Integer visible = jdbc.queryForObject(
                    "SELECT count(*) FROM password_reset_tokens", Integer.class);
            assertThat(visible).isEqualTo(1);
        })).doesNotThrowAnyException();
    }

    @Test
    void acceptsGoogleUserWithoutPasswordOrPhone() {
        User google = User.builder()
                .username("googleuser")
                .firstName("Ana")
                .lastName("Google")
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .build();

        assertThatCode(() -> persist(google)).doesNotThrowAnyException();
    }

    // ---------- Consumo ----------

    @Test
    void tokenIsConsumedOnlyOnce() {
        User user = user("once");
        UUID token = token(user, later());

        assertThat(consume(user.getId(), token, now())).isEqualTo(1);
        assertThat(consume(user.getId(), token, now())).isZero();
    }

    @Test
    void onlyOneThreadWinsTheRace() throws Exception {
        User user = user("race");
        UUID token = token(user, later());
        CountDownLatch start = new CountDownLatch(1);
        int winners = 0;

        try (var pool = Executors.newFixedThreadPool(16)) {
            var results = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 64; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return consume(user.getId(), token, now());
                }));
            }
            start.countDown();
            for (var result : results) {
                winners += result.get();
            }
        }

        assertThat(winners).isEqualTo(1);
    }

    @Test
    void tokenExpiringExactlyNowIsRejected() {
        User user = user("edge");
        Instant now = now();
        UUID token = token(user, now);

        assertThat(consume(user.getId(), token, now)).isZero();
    }

    @Test
    void expiredTokenIsRejected() {
        User user = user("expired");
        UUID token = token(user, now().minusSeconds(1));

        assertThat(consume(user.getId(), token, now())).isZero();
    }

    @Test
    void anotherUserCannotConsumeMyToken() {
        User owner = user("owner");
        User attacker = user("attacker");
        UUID token = token(owner, later());

        assertThat(consume(attacker.getId(), token, now())).isZero();
        assertThat(consume(owner.getId(), token, now())).isEqualTo(1);
    }

    @Test
    void rollbackLeavesTokenAvailable() {
        User user = user("rollback");
        UUID token = token(user, later());

        tx().executeWithoutResult(status -> {
            assertThat(repository.consumeIfValid(user.getId(), token, now())).isEqualTo(1);
            status.setRollbackOnly();
        });

        assertThat(consume(user.getId(), token, now())).isEqualTo(1);
    }

    // ---------- Invalidación e integridad ----------

    @Test
    void invalidationOnlyAffectsThatUser() {
        User one = user("one");
        User two = user("two");
        UUID first = token(one, later());
        UUID second = token(one, later());
        UUID other = token(two, later());

        tx().executeWithoutResult(s -> repository.invalidatePendingTokens(one.getId(), now()));

        assertThat(consume(one.getId(), first, now())).isZero();
        assertThat(consume(one.getId(), second, now())).isZero();
        assertThat(consume(two.getId(), other, now())).isEqualTo(1);
    }

    @Test
    void invalidationKeepsOriginalConsumptionDate() {
        User user = user("audit");
        UUID token = token(user, later());
        Instant consumedAt = now();
        consume(user.getId(), token, consumedAt);

        tx().executeWithoutResult(s ->
                repository.invalidatePendingTokens(user.getId(), consumedAt.plusSeconds(60)));

        Boolean unchanged = jdbc.queryForObject(
                "SELECT consumed_at = ?::timestamptz FROM password_reset_tokens WHERE token_id = ?",
                Boolean.class, consumedAt.toString(), token);
        assertThat(unchanged).isTrue();
    }

    @Test
    void duplicatedTokenIdIsRejected() {
        User user = user("dup");
        UUID token = token(user, later());
        String sql = """
                INSERT INTO password_reset_tokens (user_id, token_id, expires_at)
                VALUES (?, ?, now())
                """;

        assertThatThrownBy(() -> jdbc.update(sql, user.getId(), token))
                .hasMessageContaining("uk_password_reset_tokens_token_id");
    }

    @Test
    void deletingUserDeletesItsTokens() {
        User user = user("cascade");
        token(user, later());

        jdbc.update("DELETE FROM users WHERE id = ?", user.getId());

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM password_reset_tokens", Integer.class)).isZero();
    }

    // ================= Permisos y RLS =================

    @Test
    void appRoleHasGrantsAndPoliciesOnEveryTable() throws SQLException {
        List<String> broken = new ArrayList<>();
        try (ResultSet rows = sql.executeQuery("""
                SELECT c.relname FROM pg_class c
                WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
                  AND c.relname <> 'flyway_schema_history'
                  AND (NOT has_table_privilege('artelier_app', c.oid, 'SELECT')
                    OR NOT has_table_privilege('artelier_app', c.oid, 'INSERT')
                    OR NOT has_table_privilege('artelier_app', c.oid, 'UPDATE')
                    OR NOT has_table_privilege('artelier_app', c.oid, 'DELETE')
                    OR NOT EXISTS (SELECT 1 FROM pg_policy p WHERE p.polrelid = c.oid))
                """)) {
            while (rows.next()) {
                broken.add(rows.getString(1));
            }
        }
        assertThat(broken).isEmpty();
    }

    @Test
    void buyerCannotReadOrTouchForeignOrdersItemsOrPayments() throws SQLException {
        Purchase victim = purchase();
        String attacker = user();
        actAs(attacker, "BUYER");

        assertThat(count("orders")).isZero();
        assertThat(count("order_items")).isZero();
        assertThat(count("payments")).isZero();
        assertThat(sql.executeUpdate("UPDATE orders SET total = 0")).isZero();
        assertThat(sql.executeUpdate("UPDATE payments SET status = 'APPROVED'")).isZero();
        assertThat(sql.executeUpdate("DELETE FROM order_items")).isZero();

        assertFails(FORBIDDEN, orderSql(victim.userId()));
        assertFails(FORBIDDEN, "INSERT INTO payments (order_id, reference, status, amount) VALUES ('"
                + victim.orderId() + "', 'FAKE', 'APPROVED', 1)");
    }

    @Test
    void buyerCannotGiveAwayOwnOrder() throws SQLException {
        Purchase mine = purchase();
        String other = user();
        actAs(mine.userId(), "BUYER");

        assertFails(FORBIDDEN, "UPDATE orders SET user_id = '" + other + "'");
    }

    @ParameterizedTest
    @CsvSource({"'',''", "'',BUYER", "'',admin", "'',SUPERADMIN"})
    void anonymousOrFakeRoleSeesNoOrders(String userId, String role) throws SQLException {
        purchase();
        actAs(userId, role);

        assertThat(count("orders")).isZero();
    }

    @Test
    void reviewsArePublicButOnlyTheAuthorWrites() throws SQLException {
        Purchase purchase = purchase();
        sql.execute(reviewSql(purchase, 5));
        actAs(user(), "BUYER");

        assertThat(count("reviews")).isEqualTo(1);
        assertThat(sql.executeUpdate("UPDATE reviews SET rating = 1")).isZero();
        assertThat(sql.executeUpdate("DELETE FROM reviews")).isZero();
        assertFails(FORBIDDEN, reviewSql(purchase, 1));
    }

    // ================= Constraints =================

    @Test
    void usernameOfFortyCharactersIsAccepted() throws SQLException {
        sql.execute(userSql("u".repeat(40)));
    }

    @Test
    void usernameIsUniqueIgnoringCase() throws SQLException {
        sql.execute(userSql("Mimi"));

        assertFails(UNIQUE, userSql("mIMI"));
    }

    @ParameterizedTest
    @CsvSource({"'a b'", "'ñandu'", "''"})
    void invalidUsernamesAreRejected(String username) throws SQLException {
        assertFails(CHECK, userSql(username));
    }

    @Test
    void namesMadeOfSpacesAreRejected() throws SQLException {
        assertFails(CHECK, "INSERT INTO users (first_name, last_name) VALUES ('   ', 'Ruiz')");
    }

    @Test
    void emailRulesHold() throws SQLException {
        String userId = user();
        String insert = "INSERT INTO user_emails (user_id, email, is_primary, is_verified, verified_at) VALUES ('"
                + userId + "', ";

        assertFails(CHECK, insert + "'a@x.com', true, false, NULL)");
        assertFails(CHECK, insert + "'a@x.com', false, true, NULL)");
        assertFails(CHECK, insert + "'a@x.com', false, false, now())");

        sql.execute(insert + "'a@x.com', true, true, now())");
        assertFails(UNIQUE, insert + "'a@x.com', false, false, NULL)");
        assertFails(UNIQUE, insert + "'b@x.com', true, true, now())");
    }

    @ParameterizedTest
    @CsvSource({"AVAILABLE,NULL", "AVAILABLE,-1", "UNLIMITED,5", "MADE_TO_ORDER,0"})
    void impossibleStockIsRejected(String type, String quantity) throws SQLException {
        String category = category();

        assertFails(CHECK, productSql(category, type, quantity));
    }

    @Test
    void sessionRevocationNeedsDateAndReasonTogether() throws SQLException {
        String insert = "INSERT INTO user_sessions (user_id, refresh_token_hash, expires_at, "
                + "revoked_at, revocation_reason) VALUES ('" + user() + "', 'h', now(), ";

        assertFails(CHECK, insert + "now(), NULL)");
        assertFails(CHECK, insert + "NULL, 'USER_LOGOUT')");
    }

    @Test
    void historyBlocksDeletion() throws SQLException {
        Purchase purchase = purchase();
        sql.execute(reviewSql(purchase, 5));

        assertFails(FOREIGN_KEY, "DELETE FROM users WHERE id = '" + purchase.userId() + "'");
        assertFails(FOREIGN_KEY, "DELETE FROM orders WHERE id = '" + purchase.orderId() + "'");
        assertFails(FOREIGN_KEY, "DELETE FROM products");
        assertFails(UNIQUE, reviewSql(purchase, 4));
    }

    // ================= Concurrencia =================

    @Test
    void onlyOneConcurrentRegistrationWins() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        int winners = 0;

        try (var pool = Executors.newFixedThreadPool(16)) {
            var results = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 16; i++) {
                String username = i % 2 == 0 ? "Racer" : "racer";
                results.add(pool.submit(() -> {
                    try (Connection own = connect(); Statement insert = own.createStatement()) {
                        start.await();
                        insert.execute(userSql(username));
                        return 1;
                    } catch (SQLException e) {
                        assertThat(e.getSQLState()).isEqualTo(UNIQUE);
                        return 0;
                    }
                }));
            }
            start.countDown();
            for (var result : results) {
                winners += result.get();
            }
        } finally {
            try (Connection own = connect(); Statement delete = own.createStatement()) {
                delete.execute("DELETE FROM users WHERE lower(username) = 'racer'");
            }
        }

        assertThat(winners).isEqualTo(1);
    }

    // ================= Acceso del dueño y admin =================

    @Test
    void buyerSeesOnlyOwnDataAndSystemSeesAll() throws SQLException {
        Purchase mine = purchase();
        purchase();
        actAs(mine.userId(), "BUYER");

        assertThat(count("orders")).isEqualTo(1);
        assertThat(count("order_items")).isEqualTo(1);
        assertThat(count("payments")).isEqualTo(1);

        sql.execute("SELECT set_config('app.role', 'SYSTEM', true)");
        assertThat(count("orders")).isEqualTo(2);
    }

    @Test
    void adminCannotTouchForeignReviews() throws SQLException {
        sql.execute(reviewSql(purchase(), 5));
        actAs(user(), "ADMIN");

        assertThat(sql.executeUpdate("UPDATE reviews SET rating = 1")).isZero();
        assertThat(sql.executeUpdate("DELETE FROM reviews")).isZero();
    }

    // ================= Esquema y mapeo JPA =================

    @Test
    void everyApplicationTableHasRowLevelSecurity() {
        assertThat(jdbc.queryForList("""
                SELECT relname FROM pg_class
                WHERE relnamespace = 'public'::regnamespace AND relkind = 'r'
                  AND NOT relrowsecurity AND relname <> 'flyway_schema_history'
                """, String.class)).isEmpty();
    }

    @Test
    void createsAndEditsProductWithNativeEnum() {
        rolledBack(() -> {
            Product product = persistProduct(persistCategory());
            product.setStockType(StockType.MADE_TO_ORDER);
            product.setStockQuantity(null);
            entityManager.flush();
            entityManager.clear();

            Product reloaded = entityManager.find(Product.class, product.getId());
            assertThat(reloaded.getStockType()).isEqualTo(StockType.MADE_TO_ORDER);
            assertThat(reloaded.getStockQuantity()).isNull();
        });
    }

    @Test
    void restoresStockComparingAgainstNativeEnum() {
        rolledBack(() -> {
            Product product = persistProduct(persistCategory());

            int updated = productRepository.restoreStock(product.getId(), 2);
            entityManager.clear();

            assertThat(updated).isEqualTo(1);
            assertThat(entityManager.find(Product.class, product.getId()).getStockQuantity()).isEqualTo(5);
        });
    }

    @Test
    void allowsProductsWithTheSameSlug() {
        rolledBack(() -> {
            Category category = persistCategory();
            persistProduct(category);

            assertThatCode(() -> persistProduct(category)).doesNotThrowAnyException();
        });
    }

    // ---------- Helpers ----------

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private static Instant now() {
        // Postgres guarda microsegundos
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant later() {
        return now().plusSeconds(900);
    }

    private User persist(User user) {
        tx().executeWithoutResult(s -> entityManager.persist(user));
        return user;
    }

    private User user(String username) {
        return persist(User.builder()
                .username(username)
                .passwordHash("hash")
                .firstName("Test")
                .lastName("User")
                .phoneCountryCode("+57")
                .phoneNumber("3001234567")
                .role(Role.BUYER)
                .status(UserStatus.ACTIVE)
                .build());
    }

    private UUID token(User user, Instant expiresAt) {
        UUID tokenId = UUID.randomUUID();
        tx().executeWithoutResult(s -> repository.save(PasswordResetToken.builder()
                .user(user)
                .tokenId(tokenId)
                .expiresAt(expiresAt)
                .build()));
        return tokenId;
    }

    private int consume(UUID userId, UUID tokenId, Instant at) {
        return tx().execute(s -> repository.consumeIfValid(userId, tokenId, at));
    }

    private void rolledBack(Runnable test) {
        tx().executeWithoutResult(status -> {
            status.setRollbackOnly();
            test.run();
        });
    }

    private Category persistCategory() {
        Category category = Category.builder().name("Cocina").slug("cocina").build();
        entityManager.persist(category);
        entityManager.flush();
        return category;
    }

    private Product persistProduct(Category category) {
        Product product = Product.builder()
                .category(category)
                .name("Taza")
                .slug("taza")
                .price(BigDecimal.TEN)
                .stockType(StockType.AVAILABLE)
                .stockQuantity(3)
                .build();
        entityManager.persist(product);
        entityManager.flush();
        return product;
    }

    // ================= Helpers =================

    private record Purchase(String userId, String orderId, String itemId, String productId) {
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private void actAs(String userId, String role) throws SQLException {
        sql.execute("SET LOCAL ROLE artelier_app");
        sql.execute("SELECT set_config('app.user_id', '" + userId + "', true)");
        sql.execute("SELECT set_config('app.role', '" + role + "', true)");
    }

    /** El savepoint evita que un error deje abortada toda la transacción. */
    private void assertFails(String state, String statement) throws SQLException {
        Savepoint savepoint = connection.setSavepoint();
        String actual = "sin error";
        try {
            sql.execute(statement);
        } catch (SQLException e) {
            actual = e.getSQLState();
        }
        connection.rollback(savepoint);
        assertThat(actual).as(statement).isEqualTo(state);
    }

    private String id(String insert) throws SQLException {
        try (ResultSet result = sql.executeQuery(insert + " RETURNING id")) {
            result.next();
            return result.getString(1);
        }
    }

    private int count(String table) throws SQLException {
        try (ResultSet result = sql.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static String userSql(String username) {
        return "INSERT INTO users (username, first_name, last_name) VALUES ('"
                + username + "', 'Ana', 'Ruiz')";
    }

    private String user() throws SQLException {
        return id("INSERT INTO users (first_name, last_name) VALUES ('Ana', 'Ruiz')");
    }

    private String category() throws SQLException {
        String name = UUID.randomUUID().toString();
        return id("INSERT INTO categories (name, slug) VALUES ('" + name + "', '" + name + "')");
    }

    private static String productSql(String category, String type, String quantity) {
        return "INSERT INTO products (category_id, name, slug, price, stock_type, stock_quantity) VALUES ('"
                + category + "', 'Taza', 'taza', 1, '" + type + "', " + quantity + ")";
    }

    private static String orderSql(String userId) {
        return "INSERT INTO orders (user_id, status, customer_email, subtotal, total, shipping_address) "
                + "VALUES ('" + userId + "', 'PAID', 'a@x.com', 1, 1, 'Calle 1')";
    }

    private Purchase purchase() throws SQLException {
        String userId = user();
        String productId = id(productSql(category(), "AVAILABLE", "3"));
        String orderId = id(orderSql(userId));
        String itemId = id("INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES ('"
                + orderId + "', '" + productId + "', 1, 1)");
        sql.execute("INSERT INTO payments (order_id, reference, status, amount) VALUES ('"
                + orderId + "', '" + UUID.randomUUID() + "', 'PENDING', 1)");
        return new Purchase(userId, orderId, itemId, productId);
    }

    private static String reviewSql(Purchase p, int rating) {
        return "INSERT INTO reviews (user_id, order_items_id, product_id, rating) VALUES ('"
                + p.userId() + "', '" + p.itemId() + "', '" + p.productId() + "', " + rating + ")";
    }
}
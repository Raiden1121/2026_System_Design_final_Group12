package edu.ncu.systemdesign;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import javax.sql.DataSource;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DatabaseMigrationTest {
    private EmbeddedPostgres postgres;
    private JdbcTemplate jdbc;

    @BeforeAll
    void startDatabase() throws IOException {
        postgres = EmbeddedPostgres.builder().start();
        DataSource dataSource = postgres.getPostgresDatabase();
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterAll
    void stopDatabase() throws IOException {
        if (postgres != null) postgres.close();
    }

    @Test
    void createsNineModelsAndChatJoinTables() {
        Set<String> tables = new HashSet<>(jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema='public'", String.class));
        assertThat(tables).contains("users", "products", "chats", "messages", "notifications",
                "favorites", "reports", "transactions", "ratings", "chat_participants", "chat_deleted_by");
    }

    @Test
    void uniqueKeysRejectDuplicateUsersFavoritesAndRatings() {
        int seller = createUser("unique-seller@example.invalid", "UNIQUE-SELLER");
        int buyer = createUser("unique-buyer@example.invalid", "UNIQUE-BUYER");
        int product = createProduct(seller, "Unique product");
        int transaction = createTransaction(product, buyer, seller);

        assertThatThrownBy(() -> createUser("unique-seller@example.invalid", "OTHER-ID"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> createUser("other@example.invalid", "UNIQUE-BUYER"))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("insert into favorites(user_id,product_id) values (?,?)", buyer, product);
        assertThatThrownBy(() -> jdbc.update("insert into favorites(user_id,product_id) values (?,?)", buyer, product))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("insert into ratings(transaction_id,rater_id,rated_user_id,score) values (?,?,?,?)",
                transaction, buyer, seller, 5);
        assertThatThrownBy(() -> jdbc.update("insert into ratings(transaction_id,rater_id,rated_user_id,score) values (?,?,?,?)",
                transaction, buyer, seller, 4)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void productDeleteCascadesFavoritesAndReportsButPreservesMessages() {
        int seller = createUser("delete-seller@example.invalid", "DELETE-SELLER");
        int buyer = createUser("delete-buyer@example.invalid", "DELETE-BUYER");
        int product = createProduct(seller, "Disposable product");
        int chat = jdbc.queryForObject("insert into chats default values returning id", Integer.class);
        jdbc.update("insert into chat_participants(chat_id,user_id) values (?,?),(?,?)",
                chat, seller, chat, buyer);
        int message = jdbc.queryForObject(
                "insert into messages(content,product_id,sender_id,chat_id) values ('shared',?,?,?) returning id",
                Integer.class, product, buyer, chat);
        jdbc.update("insert into favorites(user_id,product_id) values (?,?)", buyer, product);
        jdbc.update("insert into reports(user_id,product_id,reason) values (?,?,'demo')", buyer, product);
        jdbc.update("delete from products where id=?", product);

        assertThat(jdbc.queryForObject("select count(*) from favorites where product_id=?", Integer.class, product)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from reports where product_id=?", Integer.class, product)).isZero();
        assertThat(jdbc.queryForObject("select product_id from messages where id=?", Integer.class, message)).isNull();

        int activeProduct = createProduct(seller, "Transacted product");
        createTransaction(activeProduct, buyer, seller);
        assertThatThrownBy(() -> jdbc.update("delete from products where id=?", activeProduct))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("delete from users where id=?", seller))
                .isInstanceOf(DataIntegrityViolationException.class);

        int emptyChat = jdbc.queryForObject("insert into chats default values returning id", Integer.class);
        jdbc.update("insert into chat_participants(chat_id,user_id) values (?,?)", emptyChat, buyer);
        jdbc.update("insert into chat_deleted_by(chat_id,user_id) values (?,?)", emptyChat, buyer);
        jdbc.update("delete from chats where id=?", emptyChat);
        assertThat(jdbc.queryForObject("select count(*) from chat_participants where chat_id=?", Integer.class, emptyChat)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from chat_deleted_by where chat_id=?", Integer.class, emptyChat)).isZero();
    }

    @Test
    void migrationCanBuildAnotherEmptyDatabase() {
        jdbc.execute("create database marketplace_fresh_rebuild");
        String url = postgres.getJdbcUrl("postgres", "marketplace_fresh_rebuild");
        DataSource fresh = new DriverManagerDataSource(url, "postgres", "postgres");
        assertThat(Flyway.configure().dataSource(fresh).load().migrate().migrationsExecuted).isEqualTo(1);
        assertThat(new JdbcTemplate(fresh).queryForObject(
                "select count(*) from information_schema.tables where table_schema='public' and table_name='ratings'",
                Integer.class)).isEqualTo(1);
        new ResourceDatabasePopulator(new ClassPathResource("db/demo/seed.sql")).execute(fresh);
        assertThat(new JdbcTemplate(fresh).queryForObject("select count(*) from users", Integer.class)).isEqualTo(2);
        assertThat(new JdbcTemplate(fresh).queryForObject("select count(*) from products", Integer.class)).isEqualTo(1);
    }

    private int createUser(String email, String studentId) {
        return jdbc.queryForObject(
                "insert into users(email,password,name,student_id) values (?,'!disabled!','Demo',?) returning id",
                Integer.class, email, studentId);
    }

    private int createProduct(int seller, String title) {
        return jdbc.queryForObject(
                "insert into products(title,price,description,images,category,seller_id) "
                        + "values (?,100,'Demo','[]','Books',?) returning id",
                Integer.class, title, seller);
    }

    private int createTransaction(int product, int buyer, int seller) {
        return jdbc.queryForObject(
                "insert into transactions(product_id,buyer_id,seller_id) values (?,?,?) returning id",
                Integer.class, product, buyer, seller);
    }
}

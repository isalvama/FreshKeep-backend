package com.isalvama.fresh_keep;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;


@SpringBootTest(classes = FreshKeepApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=update",
        "spring.datasource.hikari.connection-timeout=2000",
        "spring.datasource.hikari.leak-detection-threshold=2000",
        "jwt.secret=55676267733273357638792F423F4528482B4D6251655468576D5A7134743777",
        "jwt.expiration=3600000",
        "cloudinary.cloud_name=test-cloud",
        "cloudinary.api_key=test-api-key",
        "cloudinary.api_secret=test-api-secret",
        "cors.allowed-origins=http://localhost:5050"
})
@AutoConfigureMockMvc
public abstract class AbstractFreshKeepIntegrationTest {
    protected static final String API_AUTH = "/api/v1/auth";
    protected static final String API_SPACES = "/api/v1/spaces";
    protected static final String API_PRODUCTS = "/api/v1/products";
    protected static final String API_ADMIN = "/api/v1/admin";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected MockMvc mockMvc;

    @BeforeEach
    void clearProductStorageSpotHistory() {
        jdbcTemplate.update("DELETE FROM product_storage_spot_history");
    }
}

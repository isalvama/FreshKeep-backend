package com.isalvama.fresh_keep;

import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.AccountSpringDataRepository;
import com.isalvama.fresh_keep.modules.account.infrastructure.web.dto.request.AuthRequest;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductMovedExpirationDateCalculatorPort;
import com.isalvama.fresh_keep.modules.product.infrastructure.web.dto.request.DeleteProductsRequest;
import com.isalvama.fresh_keep.modules.product.infrastructure.web.dto.request.MoveProductRequest;
import com.isalvama.fresh_keep.modules.product.infrastructure.web.dto.request.UpdateProductRequest;
import com.isalvama.fresh_keep.modules.space.infrastructure.persistence.jpa.JpaSpaceSpringDataRepository;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.CreateSpaceRequest;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.StorageSpotRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

public class ProductIntegrationTest extends AbstractFreshKeepIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountSpringDataRepository accountSpringDataRepository;

    @Autowired
    private JpaSpaceSpringDataRepository spaceSpringDataRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final String EMAIL = "product-owner@email.com";
    private static final String PASSWORD = "Password1";
    private String userToken;
    private UUID spaceId;
    private UUID storageSpotId;
    private UUID newStorageSpotId;
    private UUID shoppingReceiptId;

    @BeforeEach
    void setUp() throws Exception {
        spaceSpringDataRepository.deleteAll();
        accountSpringDataRepository.deleteAll();

        userToken = registerAndLogin(EMAIL, PASSWORD);

        ResultActions spaceCreation = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                .header("Authorization", "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateSpaceRequest(
                        "Kitchen", "🏠", List.of(new StorageSpotRequest("Fridge", "FRIDGE"))))));

        String spaceResponse = spaceCreation.andReturn().getResponse().getContentAsString();
        spaceId = UUID.fromString(com.jayway.jsonpath.JsonPath.read(spaceResponse, "$.id"));
        String storageSpotIdString = com.jayway.jsonpath.JsonPath.read(spaceResponse, "$.storageSpots[0].storageSpotId");
        storageSpotId = UUID.fromString(storageSpotIdString);
        newStorageSpotId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO storage_spots (id, name, storage_spot_type, space_id) VALUES (?, ?, ?, ?)",
                newStorageSpotId, "Freezer", "FREEZER", spaceId
        );

        shoppingReceiptId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO shopping_receipts (id, status) VALUES (?, 'DRAFT')", shoppingReceiptId);
    }

    private String registerAndLogin(String email, String password) throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthRequest(email, password))))
                .andExpect(status().isCreated());

        ResultActions loginResult = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthRequest(email, password))));

        String loginResponse = loginResult.andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(loginResponse, "$.jwtString");
    }

    private UUID insertProduct(UUID storageSpotId) {
        UUID id = UUID.randomUUID();
        UUID userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", UUID.class, EMAIL);
        jdbcTemplate.update(
                "INSERT INTO products (id, name, expiration_date, suggested_storage_spot_id, actual_storage_spot_id, product_type, shopping_receipt_id, price, currency) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, "Milk", LocalDate.now().plusDays(7), storageSpotId, storageSpotId, "DAIRY", shoppingReceiptId, BigDecimal.valueOf(1.5), "USD"
        );
        jdbcTemplate.update(
                "INSERT INTO product_storage_spot_history (product_id, user_id, new_expiration_date, new_storage_spot_id) "
                        + "VALUES (?, ?, ?, ?)",
                id, userId, LocalDate.now().plusDays(7), storageSpotId
        );
        return id;
    }

    private Instant deletedAtOf(UUID productId) {
        return jdbcTemplate.queryForObject("SELECT deleted_at FROM products WHERE id = ?", Instant.class, productId);
    }

    @Nested
    @DisplayName("PATCH " + API_PRODUCTS + "/{id}/storage-spot")
    class MoveProduct {

        @MockitoBean
        private ProductMovedExpirationDateCalculatorPort expirationDateCalculatorPort;

        @Test
        void shouldMoveProductAndPersistTheNewStorageSpotAndExpirationDate() throws Exception {
            UUID productId = insertProduct(storageSpotId);
            LocalDate newExpirationDate = LocalDate.now().plusDays(15);
            org.mockito.Mockito.when(expirationDateCalculatorPort.execute(ArgumentMatchers.any()))
                    .thenReturn(newExpirationDate);

            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + productId + "/storage-spot")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new MoveProductRequest(storageSpotId, newStorageSpotId))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.productId").value(productId.toString()))
                    .andExpect(jsonPath("$.newStorageSpotId").value(newStorageSpotId.toString()))
                    .andExpect(jsonPath("$.newExpirationDate").value(newExpirationDate.toString()));

            Map<String, Object> persistedProduct = jdbcTemplate.queryForMap(
                    "SELECT actual_storage_spot_id, expiration_date FROM products WHERE id = ?", productId);
            assertEquals(newStorageSpotId, persistedProduct.get("actual_storage_spot_id"));
            assertEquals(newExpirationDate, ((java.sql.Date) persistedProduct.get("expiration_date")).toLocalDate());
        }
    }

    @Nested
    @DisplayName("PATCH " + API_PRODUCTS + "/{id}")
    class UpdateProduct {

        @Test
        void shouldUpdateProductAndReturnTheUpdatedValues() throws Exception {
            UUID productId = insertProduct(storageSpotId);
            LocalDate newExpirationDate = LocalDate.of(2026, 10, 1);

            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + productId)
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                    "Updated Milk", newExpirationDate, "FRUITS",
                                    BigDecimal.valueOf(2.75), "EUR"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.productId").value(productId.toString()))
                    .andExpect(jsonPath("$.name").value("Updated Milk"))
                    .andExpect(jsonPath("$.expirationDate").value(newExpirationDate.toString()))
                    .andExpect(jsonPath("$.productType").value("FRUITS"))
                    .andExpect(jsonPath("$.amount").value(2.75))
                    .andExpect(jsonPath("$.currency").value("Euro"));

            Map<String, Object> persistedProduct = jdbcTemplate.queryForMap(
                    "SELECT name, expiration_date, product_type, price, currency FROM products WHERE id = ?", productId);
            assertEquals("Updated Milk", persistedProduct.get("name"));
            assertEquals(newExpirationDate, ((java.sql.Date) persistedProduct.get("expiration_date")).toLocalDate());
            assertEquals("FRUITS", persistedProduct.get("product_type"));
            assertEquals(0, BigDecimal.valueOf(2.75).compareTo((BigDecimal) persistedProduct.get("price")));
            assertEquals("EUR", persistedProduct.get("currency").toString());
        }

        @Test
        void shouldPreserveCurrencyWhenOnlyAmountIsUpdated() throws Exception {
            UUID productId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + productId)
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                    null, null, null, BigDecimal.valueOf(2.25), null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amount").value(2.25))
                    .andExpect(jsonPath("$.currency").value("United States Dollar"));

            Map<String, Object> persistedProduct = jdbcTemplate.queryForMap(
                    "SELECT price, currency FROM products WHERE id = ?", productId);
            assertEquals(0, BigDecimal.valueOf(2.25).compareTo((BigDecimal) persistedProduct.get("price")));
            assertEquals("USD", persistedProduct.get("currency").toString());
        }

        @Test
        void shouldReturn400WhenProductDoesNotExist() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + UUID.randomUUID())
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                    "Updated Milk", null, null, null, null))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Business Rule Error"));
        }

        @Test
        void shouldReturn409WhenAuthenticatedUserIsNotAParticipant() throws Exception {
            UUID productId = insertProduct(storageSpotId);
            String otherUserToken = registerAndLogin("other-product-user@email.com", PASSWORD);

            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + productId)
                            .header("Authorization", "Bearer " + otherUserToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                    "Should Not Update", null, null, null, null))))
                    .andExpect(status().isConflict());

            Map<String, Object> persistedProduct = jdbcTemplate.queryForMap(
                    "SELECT name FROM products WHERE id = ?", productId);
            assertEquals("Milk", persistedProduct.get("name"));
        }

        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            UUID productId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.patch(API_PRODUCTS + "/" + productId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                    "Should Not Update", null, null, null, null))))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("DELETE " + API_PRODUCTS + "/{id}")
    class DeleteProduct {

        @DisplayName("should return 204 and soft-delete the product when authenticated as a participant")
        @Test
        void shouldReturn204AndSoftDeleteProductWhenAuthenticatedAsParticipant() throws Exception {
            UUID productId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS + "/" + productId)
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isNoContent());

            assertNotNull(deletedAtOf(productId));
        }

        @DisplayName("should return 400 when the product does not exist")
        @Test
        void shouldReturn400WhenProductDoesNotExist() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS + "/" + UUID.randomUUID())
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Business Rule Error"));
        }

        @DisplayName("should return 409 and leave the product untouched when authenticated user is not a participant of its space")
        @Test
        void shouldReturn409WhenNotAParticipant() throws Exception {
            UUID productId = insertProduct(storageSpotId);
            String otherUserToken = registerAndLogin("other-user@email.com", PASSWORD);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS + "/" + productId)
                            .header("Authorization", "Bearer " + otherUserToken))
                    .andExpect(status().isConflict());

            assertNull(deletedAtOf(productId));
        }

        @DisplayName("should return 401 when not authenticated")
        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            UUID productId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS + "/" + productId))
                    .andExpect(status().isUnauthorized());

            assertNull(deletedAtOf(productId));
        }
    }

    @Nested
    @DisplayName("DELETE " + API_PRODUCTS)
    class DeleteProducts {

        @DisplayName("should return 204 and soft-delete every product when authenticated as a participant")
        @Test
        void shouldReturn204AndSoftDeleteAllProductsWhenAuthenticatedAsParticipant() throws Exception {
            UUID milkId = insertProduct(storageSpotId);
            UUID yogurtId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS)
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new DeleteProductsRequest(List.of(milkId, yogurtId)))))
                    .andExpect(status().isNoContent());

            assertNotNull(deletedAtOf(milkId));
            assertNotNull(deletedAtOf(yogurtId));
        }

        @DisplayName("should return 400 and delete nothing when any requested id does not exist")
        @Test
        void shouldReturn400AndDeleteNothingWhenAnyIdDoesNotExist() throws Exception {
            UUID milkId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS)
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new DeleteProductsRequest(List.of(milkId, UUID.randomUUID())))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Business Rule Error"));

            assertNull(deletedAtOf(milkId));
        }

        @DisplayName("should return 409 and delete nothing when any product is not accessible to the authenticated user")
        @Test
        void shouldReturn409AndDeleteNothingWhenAnyProductIsNotAccessible() throws Exception {
            UUID milkId = insertProduct(storageSpotId);
            String otherUserToken = registerAndLogin("other-user@email.com", PASSWORD);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS)
                            .header("Authorization", "Bearer " + otherUserToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new DeleteProductsRequest(List.of(milkId)))))
                    .andExpect(status().isConflict());

            assertNull(deletedAtOf(milkId));
        }

        @DisplayName("should return 400 when productsIds is empty")
        @Test
        void shouldReturn400WhenProductsIdsIsEmpty() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS)
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new DeleteProductsRequest(List.of()))))
                    .andExpect(status().isBadRequest());
        }

        @DisplayName("should return 401 when not authenticated")
        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            UUID milkId = insertProduct(storageSpotId);

            mockMvc.perform(MockMvcRequestBuilders.delete(API_PRODUCTS)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new DeleteProductsRequest(List.of(milkId)))))
                    .andExpect(status().isUnauthorized());

            assertNull(deletedAtOf(milkId));
        }
    }
}

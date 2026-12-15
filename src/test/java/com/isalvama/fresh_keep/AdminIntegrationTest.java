package com.isalvama.fresh_keep;

import com.isalvama.fresh_keep.modules.account.application.port.out.dto.ResolvedEntities;
import com.isalvama.fresh_keep.modules.account.domain.model.Account;
import com.isalvama.fresh_keep.modules.account.infrastructure.security.token.JwtTokenGeneratorAdapter;
import com.isalvama.fresh_keep.shared.domain.value_object.Email;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AdminIntegrationTest extends AbstractFreshKeepIntegrationTest {
    private static final String ADMIN_EMAIL = "products-admin@email.com";
    private static final String ADMIN_PASSWORD = "Password1";

    @Autowired
    private JwtTokenGeneratorAdapter jwtTokenGeneratorAdapter;

    private String adminToken;
    private UUID spaceId;
    private UUID storageSpotId;
    private UUID shoppingReceiptId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_storage_spot_history");
        jdbcTemplate.update("DELETE FROM products");
        jdbcTemplate.update("DELETE FROM shopping_receipts");

        Account admin = Account.createAdmin(Email.of(ADMIN_EMAIL), ADMIN_PASSWORD);
        adminToken = jwtTokenGeneratorAdapter
                .generateToken(admin, ResolvedEntities.constitute(null, UUID.randomUUID().toString()))
                .token();

        spaceId = UUID.randomUUID();
        storageSpotId = UUID.randomUUID();
        shoppingReceiptId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO spaces (id, name, emoji) VALUES (?, ?, ?)",
                spaceId, "Admin test space", "🏠");
        jdbcTemplate.update(
                "INSERT INTO storage_spots (id, name, storage_spot_type, space_id) VALUES (?, ?, ?, ?)",
                storageSpotId, "Admin fridge", "FRIDGE", spaceId);
        jdbcTemplate.update("INSERT INTO shopping_receipts (id, status) VALUES (?, 'DRAFT')", shoppingReceiptId);
    }

    @Test
    void getProducts_returnsPersistedProductsUsingRequestedSortAndPagination() throws Exception {
        UUID milkId = insertProduct("Milk", "DAIRY", LocalDate.of(2026, 9, 20));
        UUID appleId = insertProduct("Apple", "FRUITS", LocalDate.of(2026, 9, 10));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/products")
                        .param("sort", "NAME_ASC")
                        .param("page", "1")
                        .param("size", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(appleId.toString()))
                .andExpect(jsonPath("$[0].name").value("Apple"))
                .andExpect(jsonPath("$[0].productType").value("FRUITS"))
                .andExpect(jsonPath("$[1].id").value(milkId.toString()))
                .andExpect(jsonPath("$[1].name").value("Milk"))
                .andExpect(jsonPath("$[1].productType").value("DAIRY"));
    }

    @Test
    void getProducts_filtersByCreator() throws Exception {
        UUID firstUserId = insertUser(LocalDate.of(2026, 3, 10));
        UUID secondUserId = insertUser(LocalDate.of(2026, 3, 10));
        UUID firstTicketId = insertTicket(firstUserId, LocalDate.of(2026, 3, 10));
        UUID secondTicketId = insertTicket(secondUserId, LocalDate.of(2026, 3, 11));
        UUID cheeseId = insertMetricProduct(firstTicketId, LocalDate.of(2026, 3, 10), "Cheese");
        UUID milkId = insertMetricProduct(firstTicketId, LocalDate.of(2026, 3, 10), "Milk");
        insertMetricProduct(secondTicketId, LocalDate.of(2026, 3, 11), "Apple");

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/products")
                        .param("creatorId", firstUserId.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(cheeseId.toString()))
                .andExpect(jsonPath("$[1].id").value(milkId.toString()));
    }

    @Test
    void getProducts_filtersByShoppingReceipt() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 3, 10));
        UUID ticketId = insertTicket(userId, LocalDate.of(2026, 3, 10));
        UUID milkId = insertMetricProduct(ticketId, LocalDate.of(2026, 3, 10), "Milk");
        insertProduct("Apple", "FRUITS", LocalDate.of(2026, 9, 10));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/products")
                        .param("shoppingReceiptId", ticketId.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(milkId.toString()))
                .andExpect(jsonPath("$[0].shoppingReceiptId").value(ticketId.toString()));
    }

    @Test
    void getProducts_returns400ForMalformedCreatorId() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/products")
                        .param("creatorId", "abc")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getProductTypes_returnsProductTypesSortedByExistingProductCount() throws Exception {
        insertProduct("Apple", "FRUITS", LocalDate.of(2026, 9, 10));
        insertProduct("Pear", "FRUITS", LocalDate.of(2026, 9, 11));
        insertProduct("Milk", "DAIRY", LocalDate.of(2026, 9, 12));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/product-types")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].productType").value("FRUITS"))
                .andExpect(jsonPath("$[0].productCount").value(2))
                .andExpect(jsonPath("$[1].productType").value("DAIRY"))
                .andExpect(jsonPath("$[1].productCount").value(1));
    }

    @Test
    void getUserRegistrations_returnsDailyRegistrationCountsWithinDateRange() throws Exception {
        insertUser(LocalDate.of(2026, 1, 10));
        insertUser(LocalDate.of(2026, 1, 10));
        insertUser(LocalDate.of(2026, 1, 11));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/users/registrations")
                        .param("from", "2026-01-10")
                        .param("to", "2026-01-11")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].date").value("2026-01-10"))
                .andExpect(jsonPath("$[0].count").value(2))
                .andExpect(jsonPath("$[1].date").value("2026-01-11"))
                .andExpect(jsonPath("$[1].count").value(1));
    }

    @Test
    void getShoppingReceiptMetrics_returnsDailyCountsForEveryoneAndOptionalCreator() throws Exception {
        UUID firstUserId = insertUser(LocalDate.of(2026, 2, 10));
        UUID secondUserId = insertUser(LocalDate.of(2026, 2, 10));
        insertTicket(firstUserId, LocalDate.of(2026, 2, 10));
        insertTicket(firstUserId, LocalDate.of(2026, 2, 10));
        insertTicket(secondUserId, LocalDate.of(2026, 2, 11));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/shopping-receipts")
                        .param("from", "2026-02-10")
                        .param("to", "2026-02-11")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date").value("2026-02-10"))
                .andExpect(jsonPath("$[0].totalReceipts").value(2))
                .andExpect(jsonPath("$[1].date").value("2026-02-11"))
                .andExpect(jsonPath("$[1].totalReceipts").value(1));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/shopping-receipts")
                        .param("from", "2026-02-10")
                        .param("to", "2026-02-11")
                        .param("creatorId", firstUserId.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].date").value("2026-02-10"))
                .andExpect(jsonPath("$[0].totalReceipts").value(2));
    }

    @Test
    void getProducts_returnsDailyCountsForEveryoneAndOptionalUser() throws Exception {
        UUID firstUserId = insertUser(LocalDate.of(2026, 3, 10));
        UUID secondUserId = insertUser(LocalDate.of(2026, 3, 10));
        UUID firstTicketId = insertTicket(firstUserId, LocalDate.of(2026, 3, 10));
        UUID secondTicketId = insertTicket(secondUserId, LocalDate.of(2026, 3, 11));
        insertMetricProduct(firstTicketId, LocalDate.of(2026, 3, 10), "Milk");
        insertMetricProduct(firstTicketId, LocalDate.of(2026, 3, 10), "Cheese");
        insertMetricProduct(secondTicketId, LocalDate.of(2026, 3, 11), "Apple");

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/products")
                        .param("from", "2026-03-10")
                        .param("to", "2026-03-11")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date").value("2026-03-10"))
                .andExpect(jsonPath("$[0].count").value(2))
                .andExpect(jsonPath("$[1].date").value("2026-03-11"))
                .andExpect(jsonPath("$[1].count").value(1));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/products")
                        .param("from", "2026-03-10")
                        .param("to", "2026-03-11")
                        .param("creatorId", firstUserId.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].date").value("2026-03-10"))
                .andExpect(jsonPath("$[0].count").value(2));
    }

    @Test
    void getProduct_returnsCompleteProductDetails() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 3, 10));
        UUID receiptId = insertTicket(userId, LocalDate.of(2026, 3, 10));
        UUID productId = insertMetricProduct(receiptId, LocalDate.of(2026, 3, 10), "Milk");
        jdbcTemplate.update("UPDATE users SET username = ? WHERE id = ?", "product-owner", userId);
        jdbcTemplate.update("UPDATE shopping_receipts SET store_name = ? WHERE id = ?", "Fresh Store", receiptId);
        jdbcTemplate.update("UPDATE products SET price = ?, currency = ? WHERE id = ?", new BigDecimal("1.50"), "USD", productId);

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/products/" + productId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(productId.toString()))
                .andExpect(jsonPath("$.name").value("Milk"))
                .andExpect(jsonPath("$.productType").value("OTHER"))
                .andExpect(jsonPath("$.actualStorageSpotId").value(storageSpotId.toString()))
                .andExpect(jsonPath("$.creatorId").value(userId.toString()))
                .andExpect(jsonPath("$.creatorUsername").value("product-owner"))
                .andExpect(jsonPath("$.spaceId").value(spaceId.toString()))
                .andExpect(jsonPath("$.storeName").value("Fresh Store"))
                .andExpect(jsonPath("$.shoppingReceiptId").value(receiptId.toString()))
                .andExpect(jsonPath("$.price").value(1.5))
                .andExpect(jsonPath("$.currency").value("USD"));
    }

    @Test
    void getReceiptDailySummary_groupsByCreationDateWhileFilteringByPurchaseDateRange() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 4, 10));
        UUID firstReceiptId = insertTicket(userId, LocalDate.of(2026, 4, 10));
        UUID secondReceiptId = insertTicket(userId, LocalDate.of(2026, 4, 10));
        insertMetricProduct(firstReceiptId, LocalDate.of(2026, 4, 10), "Milk");
        insertMetricProduct(secondReceiptId, LocalDate.of(2026, 4, 10), "Apple");
        // Purchased the day before they were uploaded: the from/to filter matches on the purchase
        // day, but the metric itself is grouped by the day the receipts were CREATED.
        jdbcTemplate.update("UPDATE shopping_receipts SET purchase_date = ? WHERE id IN (?, ?)",
                Timestamp.valueOf(LocalDate.of(2026, 4, 9).atStartOfDay().plusHours(12)), firstReceiptId, secondReceiptId);

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/metrics/shopping-receipts")
                        .param("from", "2026-04-09")
                        .param("to", "2026-04-09")
                        .param("creatorId", userId.toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].date").value("2026-04-10"))
                .andExpect(jsonPath("$[0].totalReceipts").value(2));
    }

    @Test
    void getReceipts_returnsReceiptSummariesForDateRange() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 5, 10));
        UUID firstReceiptId = insertTicket(userId, LocalDate.of(2026, 5, 10));
        UUID secondReceiptId = insertTicket(userId, LocalDate.of(2026, 5, 11));
        jdbcTemplate.update("UPDATE shopping_receipts SET store_name = ? WHERE id = ?", "Alpha", firstReceiptId);
        jdbcTemplate.update("UPDATE shopping_receipts SET store_name = ? WHERE id = ?", "Beta", secondReceiptId);
        // Usernames are unique, and this class doesn't clear users between tests.
        jdbcTemplate.update("UPDATE users SET username = ? WHERE id = ?", "receipts-list-owner", userId);
        String email = jdbcTemplate.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
        insertMetricProduct(firstReceiptId, LocalDate.of(2026, 5, 10), "Milk");
        insertMetricProduct(firstReceiptId, LocalDate.of(2026, 5, 10), "Bread");

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/shopping-receipts")
                        .param("from", "2026-05-10")
                        .param("to", "2026-05-11")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(30))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content", hasSize(2)))
                // Newest purchase first.
                .andExpect(jsonPath("$.content[0].id").value(secondReceiptId.toString()))
                .andExpect(jsonPath("$.content[0].productCount").value(0))
                .andExpect(jsonPath("$.content[1].id").value(firstReceiptId.toString()))
                .andExpect(jsonPath("$.content[1].storeName").value("Alpha"))
                .andExpect(jsonPath("$.content[1].creatorId").value(userId.toString()))
                .andExpect(jsonPath("$.content[1].creatorEmail").value(email))
                .andExpect(jsonPath("$.content[1].creatorUsername").value("receipts-list-owner"))
                .andExpect(jsonPath("$.content[1].spaceId").value(spaceId.toString()))
                .andExpect(jsonPath("$.content[1].spaceName").value("Admin test space"))
                .andExpect(jsonPath("$.content[1].purchaseDate").value("2026-05-10"))
                .andExpect(jsonPath("$.content[1].productCount").value(2));
    }

    @Test
    void getReceipts_pagesWithTotal() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 5, 10));
        UUID newest = insertTicket(userId, LocalDate.of(2026, 5, 12));
        UUID middle = insertTicket(userId, LocalDate.of(2026, 5, 11));
        UUID oldest = insertTicket(userId, LocalDate.of(2026, 5, 10));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/shopping-receipts")
                        .param("from", "2026-05-10")
                        .param("to", "2026-05-12")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].id").value(newest.toString()))
                .andExpect(jsonPath("$.content[1].id").value(middle.toString()))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/shopping-receipts")
                        .param("from", "2026-05-10")
                        .param("to", "2026-05-12")
                        .param("page", "2")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(oldest.toString()))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void getReceipts_rejectsInvalidPaging() throws Exception {
        for (String[] paging : new String[][]{{"page", "0"}, {"size", "0"}, {"size", "41"}}) {
            mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/shopping-receipts")
                            .param("from", "2026-05-10")
                            .param("to", "2026-05-12")
                            .param(paging[0], paging[1])
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void getReceipt_returnsExpandedCreatorSpaceAndProducts() throws Exception {
        UUID userId = insertUser(LocalDate.of(2026, 6, 10));
        jdbcTemplate.update("UPDATE users SET username = ? WHERE id = ?", "receipt-owner", userId);
        UUID receiptId = insertTicket(userId, LocalDate.of(2026, 6, 10));
        jdbcTemplate.update("UPDATE shopping_receipts SET store_name = ? WHERE id = ?", "Fresh Store", receiptId);
        insertMetricProduct(receiptId, LocalDate.of(2026, 6, 10), "Milk");
        // Added a day later, so it is listed second; then deleted.
        UUID breadId = insertMetricProduct(receiptId, LocalDate.of(2026, 6, 11), "Bread");
        jdbcTemplate.update("UPDATE products SET deleted_at = CURRENT_TIMESTAMP WHERE id = ?", breadId);

        mockMvc.perform(MockMvcRequestBuilders.get(API_ADMIN + "/shopping-receipts/" + receiptId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(receiptId.toString()))
                .andExpect(jsonPath("$.creatorId").value(userId.toString()))
                .andExpect(jsonPath("$.creatorUsername").value("receipt-owner"))
                .andExpect(jsonPath("$.creatorEmail").exists())
                .andExpect(jsonPath("$.spaceId").value(spaceId.toString()))
                .andExpect(jsonPath("$.spaceName").value("Admin test space"))
                .andExpect(jsonPath("$.storeName").value("Fresh Store"))
                .andExpect(jsonPath("$.products", hasSize(2)))
                .andExpect(jsonPath("$.products[0].name").value("Milk"))
                .andExpect(jsonPath("$.products[0].deleted").value(false))
                .andExpect(jsonPath("$.products[1].name").value("Bread"))
                .andExpect(jsonPath("$.products[1].deleted").value(true));
    }

    private UUID insertUser(LocalDate createdDate) {
        UUID accountId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Timestamp createdAt = Timestamp.valueOf(createdDate.atStartOfDay().plusHours(12));
        jdbcTemplate.update(
                "INSERT INTO accounts (id, email, password_hash, created_at) VALUES (?, ?, ?, ?)",
                accountId, "metrics-" + suffix + "@email.com", "hash", createdAt);
        jdbcTemplate.update(
                "INSERT INTO users (id, account_id, email, created_at) VALUES (?, ?, ?, ?)",
                userId, accountId, "metrics-" + suffix + "@email.com", createdAt);
        return userId;
    }

    private UUID insertTicket(UUID creatorId, LocalDate createdDate) {
        UUID ticketId = UUID.randomUUID();
        Timestamp createdAt = Timestamp.valueOf(createdDate.atStartOfDay().plusHours(12));
        jdbcTemplate.update(
                "INSERT INTO shopping_receipts (id, creator_id, space_id, created_at, purchase_date, status) VALUES (?, ?, ?, ?, ?, 'DRAFT')",
                ticketId, creatorId, spaceId, createdAt, createdAt);
        return ticketId;
    }

    private UUID insertMetricProduct(UUID ticketId, LocalDate createdDate, String name) {
        Timestamp createdAt = Timestamp.valueOf(createdDate.atStartOfDay().plusHours(12));
        UUID productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (id, name, expiration_date, suggested_storage_spot_id, actual_storage_spot_id, product_type, shopping_receipt_id, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, 'OTHER', ?, ?)",
                productId, name, createdDate.plusDays(7), storageSpotId, storageSpotId, ticketId, createdAt);
        return productId;
    }

    private UUID insertProduct(String name, String productType, LocalDate expirationDate) {
        UUID productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (id, name, expiration_date, suggested_storage_spot_id, actual_storage_spot_id, product_type, shopping_receipt_id) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)",
                productId, name, expirationDate, storageSpotId, storageSpotId, productType, shoppingReceiptId);
        return productId;
    }
}

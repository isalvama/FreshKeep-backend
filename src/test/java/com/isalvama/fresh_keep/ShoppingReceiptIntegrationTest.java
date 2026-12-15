package com.isalvama.fresh_keep;

import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.AccountSpringDataRepository;
import com.isalvama.fresh_keep.modules.account.infrastructure.web.dto.request.AuthRequest;
import com.isalvama.fresh_keep.modules.product.domain.model.ProductType;
import com.isalvama.fresh_keep.modules.space.infrastructure.persistence.jpa.JpaSpaceSpringDataRepository;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.CreateSpaceRequest;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.StorageSpotRequest;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
public class ShoppingReceiptIntegrationTest extends AbstractFreshKeepIntegrationTest{

    /**
     * Exercises the real end-to-end flow with real receipt photos: real Gemini extraction, real Ollama
     * review, real Cloudinary upload, real Postgres persistence - nothing mocked. Not part of the default
     * `mvn test` run (see the "llm-eval" surefire exclusion in pom.xml).
     * <p>
     * To run it: drop one or more .jpg/.jpeg/.png receipt photos into src/test/resources/receipts
     * (gitignored - never commit real receipt photos), have a local Ollama daemon running with the
     * configured model pulled, and run with real credentials, e.g.:
     * {@code GOOGLE_GENAI_API_KEY=... CLOUDINARY_CLOUD_NAME=... CLOUDINARY_API_KEY=... CLOUDINARY_API_SECRET=... mvn test -Dtest='ShoppingReceiptIntegrationTest$ProcessNewShoppingReceipt' -DexcludedGroups=}
     * <p>
     * Any missing prerequisite (credentials, Ollama, image files) makes this skip cleanly rather than fail.
     */
    @Nested
    @Tag("llm-eval")
    @DisplayName(API_SPACES + "/{spaceId}/receipt-images")
    @TestPropertySource(properties = {
            "spring.ai.google.genai.api-key=${GOOGLE_GENAI_API_KEY:dummy-key-for-context-boot}",
            "cloudinary.cloud_name=${CLOUDINARY_CLOUD_NAME:}",
            "cloudinary.api_key=${CLOUDINARY_API_KEY:}",
            "cloudinary.api_secret=${CLOUDINARY_API_SECRET:}"
    })
    class ProcessNewShoppingReceipt {

        private static final String EMAIL = "receipt-tester@email.com";
        private static final String PASSWORD = "Password1";
        private static final Path RECEIPTS_DIR = Path.of("src/test/resources/receipts");

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private AccountSpringDataRepository accountSpringDataRepository;

        @Autowired
        private JpaSpaceSpringDataRepository spaceSpringDataRepository;

        private String userToken;
        private String spaceId;
        private List<Path> receiptImages;

        @BeforeEach
        void setUp() throws Exception {
            Assumptions.assumeTrue(isPresent("GOOGLE_GENAI_API_KEY"),
                    "GOOGLE_GENAI_API_KEY is not set - skipping");
            Assumptions.assumeTrue(isPresent("CLOUDINARY_CLOUD_NAME") && isPresent("CLOUDINARY_API_KEY") && isPresent("CLOUDINARY_API_SECRET"),
                    "Cloudinary credentials are not set - skipping");
            Assumptions.assumeTrue(isOllamaReachable(),
                    "Ollama is not reachable on localhost:11434 - skipping");

            receiptImages = findReceiptImages();
            Assumptions.assumeTrue(!receiptImages.isEmpty(),
                    "No receipt images found in src/test/resources/receipts - drop some .jpg/.jpeg/.png files there to run this test");

            spaceSpringDataRepository.deleteAll();
            accountSpringDataRepository.deleteAll();

            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))))
                    .andExpect(status().isCreated());

            ResultActions loginResult = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))));
            userToken = com.jayway.jsonpath.JsonPath.read(loginResult.andReturn().getResponse().getContentAsString(), "$.jwtString");

            CreateSpaceRequest spaceRequest = new CreateSpaceRequest(
                    "Kitchen", "🏠",
                    List.of(
                            new StorageSpotRequest("Fridge", "FRIDGE"),
                            new StorageSpotRequest("Pantry", "PANTRY"),
                            new StorageSpotRequest("Freezer", "FREEZER")
                    )
            );
            ResultActions spaceResult = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(spaceRequest)));
            spaceId = com.jayway.jsonpath.JsonPath.read(spaceResult.andReturn().getResponse().getContentAsString(), "$.id");
        }

        private boolean isPresent(String envVar) {
            String value = System.getenv(envVar);
            return value != null && !value.isBlank();
        }

        private boolean isOllamaReachable() {
            try {
                HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:11434/api/tags"))
                        .timeout(Duration.ofSeconds(2)).GET().build();
                return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() < 500;
            } catch (Exception e) {
                return false;
            }
        }

        private List<Path> findReceiptImages() throws Exception {
            if (!Files.isDirectory(RECEIPTS_DIR)) {
                return List.of();
            }
            try (Stream<Path> stream = Files.list(RECEIPTS_DIR)) {
                return stream
                        .filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString().toLowerCase();
                            return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png");
                        })
                        .toList();
            }
        }

        @DisplayName("should extract plausible data from real shopping receipt photos")
        @Test
        void shouldProcessRealReceiptPhotosEndToEnd() throws Exception {
            Set<String> validProductTypes = Arrays.stream(ProductType.values()).map(Enum::name).collect(Collectors.toSet());

            for (Path imagePath : receiptImages) {
                byte[] content = Files.readAllBytes(imagePath);
                String contentType = imagePath.getFileName().toString().toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg";
                MockMultipartFile file = new MockMultipartFile("file", imagePath.getFileName().toString(), contentType, content);

                ResultActions result = mockMvc.perform(MockMvcRequestBuilders.multipart(API_SPACES + "/" + spaceId + "/receipt-images")
                        .file(file)
                        .header("Authorization", "Bearer " + userToken));

                String responseBody = result.andReturn().getResponse().getContentAsString();
                int status = result.andReturn().getResponse().getStatus();

                // @AutoConfigureMockMvc only auto-prints request/response details when a test fails, so this is
                // printed unconditionally to let a human eyeball the real extraction quality on passing runs too.
                System.out.println("=== " + imagePath.getFileName() + " (status " + status + ") ===");
                System.out.println(responseBody);

                assertEquals(201, status, () -> "unexpected status for " + imagePath.getFileName() + ": " + responseBody);

                String receiptImageId = com.jayway.jsonpath.JsonPath.read(responseBody, "$.receiptImageId");
                assertNotNull(receiptImageId, () -> imagePath.getFileName() + ": receiptImageId should not be null");
                assertFalse(receiptImageId.isBlank(), () -> imagePath.getFileName() + ": receiptImageId should not be blank");

                String purchaseShoppingDate = com.jayway.jsonpath.JsonPath.read(responseBody, "$.purchaseShoppingDate");
                assertNotNull(purchaseShoppingDate, () -> imagePath.getFileName() + ": purchaseShoppingDate should not be null");

                String storeName = com.jayway.jsonpath.JsonPath.read(responseBody, "$.storeName");
                assertNotNull(storeName, () -> imagePath.getFileName() + ": storeName should not be null");
                assertFalse(storeName.isBlank(), () -> imagePath.getFileName() + ": storeName should not be blank");

                List<Map<String, Object>> products = com.jayway.jsonpath.JsonPath.read(responseBody, "$.productExtractions");
                assertFalse(products.isEmpty(), () -> imagePath.getFileName() + ": should extract at least one product");

                for (Map<String, Object> product : products) {
                    String productName = (String) product.get("productName");
                    assertNotNull(productName, () -> imagePath.getFileName() + ": productName should not be null");
                    assertFalse(productName.isBlank(), () -> imagePath.getFileName() + ": productName should not be blank");

                    String productType = (String) product.get("productType");
                    assertTrue(validProductTypes.contains(productType),
                            () -> imagePath.getFileName() + ": unexpected productType " + productType + " for " + productName);

                    assertNotNull(product.get("expirationDate"),
                            () -> imagePath.getFileName() + ": expirationDate should not be null for " + productName);
                }

                // flaggedProducts' *content* can't be asserted deterministically - whether anything gets
                // flagged depends on this specific real receipt and the real reviewer model's judgment.
                // Its structural presence as a valid (possibly empty) list is what's actually checkable here.
                List<Map<String, Object>> flaggedProducts = com.jayway.jsonpath.JsonPath.read(responseBody, "$.flaggedProducts");
                assertNotNull(flaggedProducts, () -> imagePath.getFileName() + ": flaggedProducts should not be null");
            }
        }
    }

    /**
     * Exercises the real end-to-end reprocess flow with real receipt photos: a real processNewShoppingReceipt
     * call first (real Gemini extraction, real Cloudinary upload) to obtain a receiptImageId and an initial
     * product list, then a real reProcessShoppingReceiptWithFlaggedProducts call (real Gemini re-extraction,
     * real Postgres persistence of the shopping receipt and its products) with one product flagged for
     * re-examination. Not part of the default `mvn test` run (see the "llm-eval" surefire exclusion in pom.xml).
     * <p>
     * To run it: same prerequisites as {@link ProcessNewShoppingReceipt} - drop receipt photos into
     * src/test/resources/receipts, have a local Ollama daemon running (only needed by the initial processing
     * step's review), and run with real credentials, e.g.:
     * {@code GOOGLE_GENAI_API_KEY=... CLOUDINARY_CLOUD_NAME=... CLOUDINARY_API_KEY=... CLOUDINARY_API_SECRET=... mvn test -Dtest='ShoppingReceiptIntegrationTest$ReProcessShoppingReceiptWithFlaggedProducts' -DexcludedGroups=}
     * <p>
     * Any missing prerequisite (credentials, Ollama, image files) makes this skip cleanly rather than fail.
     */
    @Nested
    @Tag("llm-eval")
    @DisplayName(API_SPACES + "/{spaceId}/shopping-receipt")
    @TestPropertySource(properties = {
            "spring.ai.google.genai.api-key=${GOOGLE_GENAI_API_KEY:dummy-key-for-context-boot}",
            "cloudinary.cloud_name=${CLOUDINARY_CLOUD_NAME:}",
            "cloudinary.api_key=${CLOUDINARY_API_KEY:}",
            "cloudinary.api_secret=${CLOUDINARY_API_SECRET:}"
    })
    class ReProcessShoppingReceiptWithFlaggedProducts {

        private static final String EMAIL = "reprocess-tester@email.com";
        private static final String PASSWORD = "Password1";
        private static final Path RECEIPTS_DIR = Path.of("src/test/resources/receipts");

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private AccountSpringDataRepository accountSpringDataRepository;

        @Autowired
        private JpaSpaceSpringDataRepository spaceSpringDataRepository;

        private String userToken;
        private String spaceId;
        private List<Path> receiptImages;

        @BeforeEach
        void setUp() throws Exception {
            Assumptions.assumeTrue(isPresent("GOOGLE_GENAI_API_KEY"),
                    "GOOGLE_GENAI_API_KEY is not set - skipping");
            Assumptions.assumeTrue(isPresent("CLOUDINARY_CLOUD_NAME") && isPresent("CLOUDINARY_API_KEY") && isPresent("CLOUDINARY_API_SECRET"),
                    "Cloudinary credentials are not set - skipping");
            Assumptions.assumeTrue(isOllamaReachable(),
                    "Ollama is not reachable on localhost:11434 - skipping");

            receiptImages = findReceiptImages();
            Assumptions.assumeTrue(!receiptImages.isEmpty(),
                    "No receipt images found in src/test/resources/receipts - drop some .jpg/.jpeg/.png files there to run this test");

            spaceSpringDataRepository.deleteAll();
            accountSpringDataRepository.deleteAll();

            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))))
                    .andExpect(status().isCreated());

            ResultActions loginResult = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))));
            userToken = com.jayway.jsonpath.JsonPath.read(loginResult.andReturn().getResponse().getContentAsString(), "$.jwtString");

            CreateSpaceRequest spaceRequest = new CreateSpaceRequest(
                    "Kitchen", "🏠",
                    List.of(
                            new StorageSpotRequest("Fridge", "FRIDGE"),
                            new StorageSpotRequest("Pantry", "PANTRY"),
                            new StorageSpotRequest("Freezer", "FREEZER")
                    )
            );
            ResultActions spaceResult = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(spaceRequest)));
            spaceId = com.jayway.jsonpath.JsonPath.read(spaceResult.andReturn().getResponse().getContentAsString(), "$.id");
        }

        private boolean isPresent(String envVar) {
            String value = System.getenv(envVar);
            return value != null && !value.isBlank();
        }

        private boolean isOllamaReachable() {
            try {
                HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:11434/api/tags"))
                        .timeout(Duration.ofSeconds(2)).GET().build();
                return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() < 500;
            } catch (Exception e) {
                return false;
            }
        }

        private List<Path> findReceiptImages() throws Exception {
            if (!Files.isDirectory(RECEIPTS_DIR)) {
                return List.of();
            }
            try (Stream<Path> stream = Files.list(RECEIPTS_DIR)) {
                return stream
                        .filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString().toLowerCase();
                            return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png");
                        })
                        .toList();
            }
        }

        // Products from the real AI extraction may have no suggestedStorageSpotId (the model is told to leave
        // it empty when nothing fits) - but ProductRequest.suggestedStorageSpotId is @NotNull, so a fallback
        // (one of the space's own storage spots) is substituted to keep this test about the reprocess flow's
        // behavior, not about whether the model always suggests a spot.
        private void addProductParams(MockHttpServletRequestBuilder builder, String prefix, int index, Map<String, Object> product, String fallbackStorageSpotId) {
            String p = prefix + "[" + index + "].";
            builder.param(p + "expirationDate", String.valueOf(product.get("expirationDate")));
            builder.param(p + "productName", String.valueOf(product.get("productName")));
            Object storageSpotId = product.get("suggestedStorageSpotId");
            builder.param(p + "suggestedStorageSpotId",
                    storageSpotId == null || storageSpotId.toString().isBlank() ? fallbackStorageSpotId : storageSpotId.toString());
            builder.param(p + "productType", String.valueOf(product.get("productType")));
            Object priceAmount = product.get("priceAmount");
            if (priceAmount != null) {
                builder.param(p + "priceAmount", priceAmount.toString());
            }
            Object currency = product.get("currency");
            if (currency != null && !currency.toString().isBlank()) {
                builder.param(p + "currency", currency.toString());
            }
        }

        @DisplayName("should reprocess a flagged product against the real receipt photo and persist the corrected shopping receipt")
        @Test
        void shouldReprocessRealReceiptPhotosEndToEnd() throws Exception {
            for (Path imagePath : receiptImages) {
                byte[] content = Files.readAllBytes(imagePath);
                String contentType = imagePath.getFileName().toString().toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg";
                MockMultipartFile file = new MockMultipartFile("file", imagePath.getFileName().toString(), contentType, content);

                ResultActions processResult = mockMvc.perform(MockMvcRequestBuilders.multipart(API_SPACES + "/" + spaceId + "/receipt-images")
                        .file(file)
                        .header("Authorization", "Bearer " + userToken));
                String processResponseBody = processResult.andReturn().getResponse().getContentAsString();
                assertEquals(201, processResult.andReturn().getResponse().getStatus(),
                        () -> "unexpected status processing " + imagePath.getFileName() + ": " + processResponseBody);

                String receiptImageId = com.jayway.jsonpath.JsonPath.read(processResponseBody, "$.receiptImageId");
                String purchaseShoppingDate = com.jayway.jsonpath.JsonPath.read(processResponseBody, "$.purchaseShoppingDate");
                String storeName = com.jayway.jsonpath.JsonPath.read(processResponseBody, "$.storeName");
                List<Map<String, Object>> products = com.jayway.jsonpath.JsonPath.read(processResponseBody, "$.productExtractions");
                String fallbackStorageSpotId = com.jayway.jsonpath.JsonPath.read(processResponseBody, "$.suggestedStorageSpots[0].storageSpotId");

                if (products.isEmpty()) {
                    continue;
                }

                MockHttpServletRequestBuilder reprocessRequest = MockMvcRequestBuilders.post(API_SPACES + "/" + spaceId + "/shopping-receipt")
                        .header("Authorization", "Bearer " + userToken)
                        .param("receiptImageId", receiptImageId)
                        .param("shoppingDate", purchaseShoppingDate)
                        .param("storeName", storeName);

                for (int i = 0; i < products.size(); i++) {
                    addProductParams(reprocessRequest, "allProducts", i, products.get(i), fallbackStorageSpotId);
                }
                addProductParams(reprocessRequest, "flaggedProducts", 0, products.getFirst(), fallbackStorageSpotId);

                ResultActions reprocessResult = mockMvc.perform(reprocessRequest);
                String reprocessResponseBody = reprocessResult.andReturn().getResponse().getContentAsString();

                System.out.println(reprocessResponseBody);

                assertEquals(201, reprocessResult.andReturn().getResponse().getStatus(),
                        () -> "unexpected status reprocessing " + imagePath.getFileName() + ": " + reprocessResponseBody);

                String shoppingReceiptId = com.jayway.jsonpath.JsonPath.read(reprocessResponseBody, "$.id");
                assertNotNull(shoppingReceiptId, () -> imagePath.getFileName() + ": shopping receipt id should not be null");
                assertFalse(shoppingReceiptId.isBlank(), () -> imagePath.getFileName() + ": shopping receipt id should not be blank");

                String reprocessedStoreName = com.jayway.jsonpath.JsonPath.read(reprocessResponseBody, "$.storeName");
                assertNotNull(reprocessedStoreName, () -> imagePath.getFileName() + ": storeName should not be null");

                List<Map<String, Object>> persistedProducts = com.jayway.jsonpath.JsonPath.read(reprocessResponseBody, "$.products");
                assertEquals(products.size(), persistedProducts.size(),
                        () -> imagePath.getFileName() + ": product count should be preserved through reprocessing");

                for (Map<String, Object> product : persistedProducts) {
                    assertNotNull(product.get("id"), () -> imagePath.getFileName() + ": persisted product should have a generated id");

                    String productName = (String) product.get("productName");
                    assertNotNull(productName, () -> imagePath.getFileName() + ": productName should not be null");
                    assertFalse(productName.isBlank(), () -> imagePath.getFileName() + ": productName should not be blank");
                }

                List<Map<String, Object>> storageSpots = com.jayway.jsonpath.JsonPath.read(reprocessResponseBody, "$.storageSpots");
                assertFalse(storageSpots.isEmpty(), () -> imagePath.getFileName() + ": storageSpots should not be empty");
            }
        }
    }
}

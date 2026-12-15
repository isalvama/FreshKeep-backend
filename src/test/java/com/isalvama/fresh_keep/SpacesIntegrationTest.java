package com.isalvama.fresh_keep;

import com.isalvama.fresh_keep.modules.account.application.port.out.dto.ResolvedEntities;
import com.isalvama.fresh_keep.modules.account.domain.model.Account;
import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.AccountSpringDataRepository;
import com.isalvama.fresh_keep.modules.account.infrastructure.persistence.jpa.JpaAccountRepositoryAdapter;
import com.isalvama.fresh_keep.modules.account.infrastructure.security.token.JwtTokenGeneratorAdapter;
import com.isalvama.fresh_keep.modules.account.infrastructure.web.dto.request.AuthRequest;
import com.isalvama.fresh_keep.modules.space.infrastructure.persistence.jpa.JpaSpaceSpringDataRepository;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.CreateSpaceRequest;
import com.isalvama.fresh_keep.modules.space.infrastructure.web.dto.request.StorageSpotRequest;
import com.isalvama.fresh_keep.shared.domain.value_object.Email;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

public class SpacesIntegrationTest extends AbstractFreshKeepIntegrationTest {
    private static final String EMAIL = "space-owner@email.com";
    private static final String PASSWORD = "Password1";
    private String userToken;
    private String userId;
    private String space1Name;
    private String storageSpotName;
    private String storageSpotType;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountSpringDataRepository accountSpringDataRepository;

    @Autowired
    private JpaSpaceSpringDataRepository spaceSpringDataRepository;

    @Autowired
    private JpaAccountRepositoryAdapter jpaAccountRepositoryAdapter;

    @Autowired
    private JwtTokenGeneratorAdapter jwtTokenGeneratorAdapter;

    @BeforeEach
    void setUp() throws Exception {
        space1Name = "Kitchen";
        storageSpotName = "Main Shelf";
        storageSpotType = "SHELF";
        spaceSpringDataRepository.deleteAll();
        accountSpringDataRepository.deleteAll();

        mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))))
                .andExpect(status().isCreated());

        ResultActions loginResult = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))));

        String loginResponse = loginResult.andReturn().getResponse().getContentAsString();
        userToken = com.jayway.jsonpath.JsonPath.read(loginResponse, "$.jwtString");
        userId = jwtTokenGeneratorAdapter.extractCustomUserPrincipal(userToken).userId();
    }

    private CreateSpaceRequest validRequest() {
        return new CreateSpaceRequest(
                space1Name,
                "🏠",
                List.of(new StorageSpotRequest(storageSpotName, storageSpotType))
        );
    }

    @Nested
    @DisplayName("POST " + API_SPACES)
    class CreateSpace {

        @DisplayName("should return 201 with the created space when authenticated as USER")
        @Test
        void shouldReturn201AndCreateSpaceSuccessfully() throws Exception {
            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));

            result.andExpect(status().isCreated())
                    .andExpect(header().string("Location", containsString(API_SPACES + "/")))
                    .andExpect(jsonPath("$.id").exists())
                    .andExpect(jsonPath("$.spaceName").value(space1Name))
                    .andExpect(jsonPath("$.creatorId").value(userId))
                    .andExpect(jsonPath("$.participantIds", hasItem(userId)))
                    .andExpect(jsonPath("$.storageSpots", hasSize(1)))
                    .andExpect(jsonPath("$.storageSpots[0].storageSpotName").value(storageSpotName))
                    .andExpect(jsonPath("$.storageSpots[0].storageSpotType").value(storageSpotType));

            assertEquals(1, spaceSpringDataRepository.count());
        }

        @DisplayName("should return 401 Unauthorized when no token is provided")
        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));

            result.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.title").value("Unauthorized"))
                    .andExpect(jsonPath("$.instance").value(API_SPACES));

            assertEquals(0, spaceSpringDataRepository.count());
        }

        @DisplayName("should return 403 Forbidden when the authenticated account does not have the USER role")
        @Test
        void shouldReturn403WhenAccountDoesNotHaveUserRole() throws Exception {
            Account admin = Account.createAdmin(Email.of("admin-only@email.com"), PASSWORD);
            jpaAccountRepositoryAdapter.save(admin);
            String adminToken = jwtTokenGeneratorAdapter
                    .generateToken(admin, ResolvedEntities.constitute(null, "adminid1234"))
                    .token();

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));

            result.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.title").value("Forbidden"))
                    .andExpect(jsonPath("$.instance").value(API_SPACES));

            assertEquals(0, spaceSpringDataRepository.count());
        }

        @DisplayName("should return 400 Bad Request when spaceName is blank")
        @Test
        void shouldReturn400WhenSpaceNameIsBlank() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(
                    "", "🏠", List.of(new StorageSpotRequest(storageSpotName, storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors.spaceName", containsString("must not be blank")));
        }

        @DisplayName("should return 400 Bad Request when spaceName exceeds max size")
        @Test
        void shouldReturn400WhenSpaceNameExceedsMaxSize() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(
                    "a".repeat(31), "🏠", List.of(new StorageSpotRequest(storageSpotName, storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors.spaceName", containsString("size must be between 0 and 30")));
        }

        @DisplayName("should return 400 Bad Request when emoji is blank")
        @Test
        void shouldReturn400WhenEmojiIsBlank() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(
                    space1Name, " ", List.of(new StorageSpotRequest(storageSpotName, storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors.emoji", containsString("must not be blank")));
        }

        @DisplayName("should return 400 Bad Request when emoji exceeds max size")
        @Test
        void shouldReturn400WhenEmojiExceedsMaxSize() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(
                    space1Name, "123456789", List.of(new StorageSpotRequest(storageSpotName, storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors.emoji", containsString("size must be between 1 and 8")));
        }

        @DisplayName("should return 400 Bad Request when storageSpots is empty")
        @Test
        void shouldReturn400WhenStorageSpotsIsEmpty() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(space1Name, "🏠", List.of());

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors.storageSpots").exists());
        }

        @DisplayName("should return 400 Bad Request when storageSpot name exceeds max size")
        @Test
        void shouldReturn400WhenStorageSpotsNameExceedsMaxSize() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(space1Name, "🏠", List.of(new StorageSpotRequest("s".repeat(31), storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors['storageSpots[0].name']", containsString("size must be between 0 and 30")));
        }

        @DisplayName("should return 400 Bad Request when storageSpot name is blank")
        @Test
        void shouldReturn400WhenStorageSpotsNameIsBlank() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(space1Name, "🏠", List.of(new StorageSpotRequest(" ", storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors['storageSpots[0].name']", containsString("must not be blank")));
        }

        @DisplayName("should return 400 Bad Request when storageSpot type is blank")
        @Test
        void shouldReturn400WhenStorageSpotsTypeIsBlank() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(space1Name, "🏠", List.of(new StorageSpotRequest(storageSpotName, " ")));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors['storageSpots[0].type']", containsString("must not be blank")));
        }

        @DisplayName("should return 400 Bad Request when storageSpot type does not match any StorageSpotTypeRequest enum constant name")
        @Test
        void shouldReturn400WhenStorageSpotsTypeDoesNotMatchAnyStorageSpotTypeRequestName() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(space1Name, "🏠", List.of(new StorageSpotRequest(storageSpotName, "INVALID_TYPE")));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Validation Error In Body Data"))
                    .andExpect(jsonPath("$.errors['storageSpots[0].type']", containsString("Invalid value")));
        }

        @DisplayName("should return 400 Bad Request when the emoji fails domain-level validation")
        @Test
        void shouldReturn400WhenEmojiIsInvalidAtDomainLevel() throws Exception {
            CreateSpaceRequest request = new CreateSpaceRequest(
                    space1Name, "abc", List.of(new StorageSpotRequest(storageSpotName, storageSpotType)));

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Business Rule Error"))
                    .andExpect(jsonPath("$.detail", containsString("not a valid emoji")));
        }
    }

    @Nested
    @DisplayName("POST " + API_SPACES + "/{spaceId}/invitations")
    class CreateSpaceInvitation {

        private UUID invitationSpaceId;

        @BeforeEach
        void createInvitationSpace() throws Exception {
            ResultActions creation = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));

            invitationSpaceId = UUID.fromString(
                    com.jayway.jsonpath.JsonPath.read(creation.andReturn().getResponse().getContentAsString(), "$.id"));
        }

        @Test
        void shouldReturn201AndPersistInvitationForSpaceParticipant() throws Exception {
            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post(
                            API_SPACES + "/" + invitationSpaceId + "/invitations")
                    .header("Authorization", "Bearer " + userToken));

            result.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").exists())
                    .andExpect(jsonPath("$.token").exists())
                    .andExpect(jsonPath("$.spaceId").value(invitationSpaceId.toString()))
                    .andExpect(jsonPath("$.userCreatorId").value(userId))
                    .andExpect(jsonPath("$.expiresAt").exists())
                    .andExpect(jsonPath("$.isActive").value(true));

            String response = result.andReturn().getResponse().getContentAsString();
            String invitationId = com.jayway.jsonpath.JsonPath.read(response, "$.id");
            String token = com.jayway.jsonpath.JsonPath.read(response, "$.token");
            Map<String, Object> persistedInvitation = jdbcTemplate.queryForMap(
                    "SELECT id, token, space_id, created_by, is_active, uses_count FROM space_invitation WHERE id = ?",
                    UUID.fromString(invitationId));

            assertEquals(UUID.fromString(invitationId), persistedInvitation.get("id"));
            assertEquals(token, persistedInvitation.get("token"));
            assertEquals(invitationSpaceId, persistedInvitation.get("space_id"));
            assertEquals(UUID.fromString(userId), persistedInvitation.get("created_by"));
            assertEquals(true, persistedInvitation.get("is_active"));
            assertEquals(0, persistedInvitation.get("uses_count"));
        }

        @Test
        void shouldReturn409WhenAuthenticatedUserIsNotAParticipant() throws Exception {
            String otherUserEmail = "inv-other@email.com";
            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest(otherUserEmail, PASSWORD))))
                    .andExpect(status().isCreated());

            ResultActions login = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest(otherUserEmail, PASSWORD))));
            String otherUserToken = com.jayway.jsonpath.JsonPath.read(
                    login.andReturn().getResponse().getContentAsString(), "$.jwtString");

            mockMvc.perform(MockMvcRequestBuilders.post(
                                    API_SPACES + "/" + invitationSpaceId + "/invitations")
                            .header("Authorization", "Bearer " + otherUserToken))
                    .andExpect(status().isConflict());

            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM space_invitation WHERE space_id = ?", Integer.class, invitationSpaceId));
        }

        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.post(
                            API_SPACES + "/" + invitationSpaceId + "/invitations"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("POST " + API_SPACES + "/invitations/{token}/join")
    class UseSpaceInvitation {

        private UUID invitationSpaceId;
        private String invitationToken;
        private String otherUserToken;
        private String otherUserId;

        @BeforeEach
        void createInvitationAndSecondUser() throws Exception {
            ResultActions creation = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));
            invitationSpaceId = UUID.fromString(
                    com.jayway.jsonpath.JsonPath.read(
                            creation.andReturn().getResponse().getContentAsString(), "$.id"));

            ResultActions invitationCreation = mockMvc.perform(MockMvcRequestBuilders.post(
                            API_SPACES + "/" + invitationSpaceId + "/invitations")
                    .header("Authorization", "Bearer " + userToken));
            invitationToken = com.jayway.jsonpath.JsonPath.read(
                    invitationCreation.andReturn().getResponse().getContentAsString(), "$.token");

            String otherUserEmail = "join-other@email.com";
            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest(otherUserEmail, PASSWORD))))
                    .andExpect(status().isCreated());

            ResultActions login = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest(otherUserEmail, PASSWORD))));
            String loginResponse = login.andReturn().getResponse().getContentAsString();
            otherUserToken = com.jayway.jsonpath.JsonPath.read(loginResponse, "$.jwtString");
            otherUserId = jwtTokenGeneratorAdapter.extractCustomUserPrincipal(otherUserToken).userId();
        }

        @Test
        void shouldReturn200AndAddAuthenticatedUserToSpace() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.post(
                                    API_SPACES + "/invitations/" + invitationToken + "/join")
                            .header("Authorization", "Bearer " + otherUserToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.spaceId").value(invitationSpaceId.toString()));

            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM spaces_participants WHERE space_id = ? AND participant_id = ?",
                    Integer.class, invitationSpaceId, UUID.fromString(otherUserId)));
            assertEquals(1, jdbcTemplate.queryForObject(
                    "SELECT uses_count FROM space_invitation WHERE token = ?",
                    Integer.class, invitationToken));
        }

        @Test
        void shouldReturn409WhenAuthenticatedUserIsAlreadyAParticipant() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.post(
                                    API_SPACES + "/invitations/" + invitationToken + "/join")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isConflict());

            assertEquals(0, jdbcTemplate.queryForObject(
                    "SELECT uses_count FROM space_invitation WHERE token = ?",
                    Integer.class, invitationToken));
        }

        @Test
        void shouldReturn401WhenNotAuthenticated() throws Exception {
            mockMvc.perform(MockMvcRequestBuilders.post(
                            API_SPACES + "/invitations/" + invitationToken + "/join"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class GetSpacesByParticipantId {

        private String user2Token;
        private String user2Id;
        private String space2Name;


        @BeforeEach
        void setUp() throws Exception {
            space1Name = "City House";
            space2Name = "Beach House";
            storageSpotName = "Freezer";
            storageSpotType = "FREEZER";

            spaceSpringDataRepository.deleteAll();
            accountSpringDataRepository.deleteAll();

            // Creation of an account and user1
            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))))
                    .andExpect(status().isCreated());


            // Creation of another account and user2
            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest("emailuser2@mail.com", "password123"))))
                    .andExpect(status().isCreated());


            // Login of the new users

            ResultActions loginResult1 = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest(EMAIL, PASSWORD))));

            String loginResponse1 = loginResult1.andReturn().getResponse().getContentAsString();
            userToken = com.jayway.jsonpath.JsonPath.read(loginResponse1, "$.jwtString");
            userId = jwtTokenGeneratorAdapter.extractCustomUserPrincipal(userToken).userId();

            ResultActions loginResult2 = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest("emailuser2@mail.com", "password123"))));

            String loginResponse2 = loginResult2.andReturn().getResponse().getContentAsString();
            user2Token = com.jayway.jsonpath.JsonPath.read(loginResponse2, "$.jwtString");
            user2Id = jwtTokenGeneratorAdapter.extractCustomUserPrincipal(user2Token).userId();
        }

        private CreateSpaceRequest createSpaceRequest(String spaceName, String emoji, List<StorageSpotRequest> storageSpotRequests) {
            return new CreateSpaceRequest(
                    spaceName,
                    emoji,
                    storageSpotRequests
            );
        }

        @DisplayName("should return 200 OK with the spaces data a user is a participant in")
        @Test
        void shouldReturn200WithDataOfSpaceUser1IsParticipant() throws Exception {

            // Creation of space 1 with user 1 as creator
            ResultActions creationOfSpace1 = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(createSpaceRequest(space1Name, "🏠", List.of(new StorageSpotRequest(storageSpotName, storageSpotType))))));

            String creationOfSpace1Result = creationOfSpace1.andReturn().getResponse().getContentAsString();
            String space1Id = com.jayway.jsonpath.JsonPath.read(creationOfSpace1Result, "$.id");

            ResultActions result1 = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON));

            result1.andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(space1Id))
                    .andExpect(jsonPath("$[0].spaceName").value(space1Name))
                    .andExpect(jsonPath("$[0].creatorId").value(userId))
                    .andExpect(jsonPath("$[0].participantIds", hasItem(userId)))
                    .andExpect(jsonPath("$[0].storageSpots", hasSize(1)))
                    .andExpect(jsonPath("$[0].storageSpots[0].storageSpotName").value(storageSpotName))
                    .andExpect(jsonPath("$[0].storageSpots[0].storageSpotType").value(storageSpotType));

            // Creation of space 2 with user 2 as creator
            ResultActions creationOfSpace2 = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + user2Token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(createSpaceRequest(space2Name, "🏠", List.of(new StorageSpotRequest(storageSpotName, storageSpotType))))));

            String creationOfSpace2Result = creationOfSpace2.andReturn().getResponse().getContentAsString();
            String space2Id = com.jayway.jsonpath.JsonPath.read(creationOfSpace2Result, "$.id");

            ResultActions result2 = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES)
                    .header("Authorization", "Bearer " + user2Token)
                    .contentType(MediaType.APPLICATION_JSON));

            result2.andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(space2Id))
                    .andExpect(jsonPath("$[0].spaceName").value(space2Name))
                    .andExpect(jsonPath("$[0].creatorId").value(user2Id))
                    .andExpect(jsonPath("$[0].participantIds", hasItem(user2Id)))
                    .andExpect(jsonPath("$[0].storageSpots", hasSize(1)));

            assertEquals(2, spaceSpringDataRepository.count());
        }

        @DisplayName("should return 200 with an empty list when retrieving list of spaces of a new user")
        @Test
        void shouldReturn200OkWithEmptyList() throws Exception {

            // Creation of an account and a user
            mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/register/user")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new AuthRequest("emailuser3@mail.com", "password12"))))
                    .andExpect(status().isCreated());

            // Login of the new users
            ResultActions loginResult = mockMvc.perform(MockMvcRequestBuilders.post(API_AUTH + "/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new AuthRequest("emailuser3@mail.com", "password12"))));

            String loginResponse = loginResult.andReturn().getResponse().getContentAsString();
            userToken = com.jayway.jsonpath.JsonPath.read(loginResponse, "$.jwtString");

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
        }

        @DisplayName("should return 401 Unauthorized when an invalid token is sent as param")
        @Test
        void shouldReturn401UnauthorizedWhenAnInvalidTokenIsSent() throws Exception {

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES)
                    .header("Authorization", "Bearer " + "invalid-user-token")
                    .contentType(MediaType.APPLICATION_JSON));

            result.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.title").value("Unauthorized"))
                    .andExpect(jsonPath("$.detail", containsString("Must be authenticated to access this resource")));
        }

        @DisplayName("should return 403 Forbidden when an admin token is sent as param")
        @Test
        void shouldReturn403ForbiddenWhenAnAdminTokenIsSent() throws Exception {

            Account admin = Account.createAdmin(Email.of("admin@mail.com"), PASSWORD);
            jpaAccountRepositoryAdapter.save(admin);
            String adminToken = jwtTokenGeneratorAdapter.generateToken(admin, ResolvedEntities.constitute(null, "adminid1234")).token();

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON));

            result.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.title").value("Forbidden"))
                    .andExpect(jsonPath("$.detail", containsString("Access Denied")));
        }
    }

    @Nested
    @DisplayName("GET " + API_SPACES + "/{spaceId}/overview")
    class GetOverview {

        @Autowired
        private JdbcTemplate jdbcTemplate;

        private String overviewSpaceId;
        private UUID overviewStorageSpotId;

        @BeforeEach
        void setUp() throws Exception {
            ResultActions creation = mockMvc.perform(MockMvcRequestBuilders.post(API_SPACES)
                    .header("Authorization", "Bearer " + userToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(validRequest())));

            String creationResponse = creation.andReturn().getResponse().getContentAsString();
            overviewSpaceId = com.jayway.jsonpath.JsonPath.read(creationResponse, "$.id");
            String storageSpotId = com.jayway.jsonpath.JsonPath.read(creationResponse, "$.storageSpots[0].storageSpotId");
            overviewStorageSpotId = UUID.fromString(storageSpotId);
        }

        // Not a precise benchmark - its job is to catch a real regression (e.g. an accidental N+1 query
        // per product) rather than measure exact latency, hence the generous time budget.
        @DisplayName("should return 200 within a generous time budget for a space with a large number of products")
        @Test
        void shouldReturnOverviewWithinTimeBudgetForALargeNumberOfProducts() throws Exception {
            int productCount = 500;
            insertProducts(productCount, UUID.fromString(overviewSpaceId), overviewStorageSpotId);

            long startNanos = System.nanoTime();

            ResultActions result = mockMvc.perform(MockMvcRequestBuilders.get(API_SPACES + "/" + overviewSpaceId + "/overview")
                    .header("Authorization", "Bearer " + userToken));

            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$.productResults", hasSize(productCount)));

            long budgetMs = 3000;
            assertTrue(elapsedMs < budgetMs, () -> "Expected the overview endpoint to respond within " + budgetMs
                    + "ms for " + productCount + " products, but took " + elapsedMs + "ms - possible N+1 query"
                    + " or other regression in the products lookup path.");
        }

        private void insertProducts(int count, UUID spaceId, UUID storageSpotId) {
            List<Object[]> batchArgs = new java.util.ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                batchArgs.add(new Object[]{
                        UUID.randomUUID(), "Product " + i, LocalDate.now().plusDays(i % 60),
                        storageSpotId, storageSpotId, "OTHER", BigDecimal.valueOf(1.0), "USD"
                });
            }
            jdbcTemplate.batchUpdate(
                    "INSERT INTO products (id, name, expiration_date, suggested_storage_spot_id, actual_storage_spot_id, product_type, price, currency) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    batchArgs
            );
        }
    }
}


package com.procurex.security;

import com.procurex.testsupport.IsolatedMySqlIntegrationTest;
import com.procurex.testsupport.IntegrationTestUserFixtures;
import com.procurex.entity.Role;
import com.procurex.entity.User;
import com.procurex.repository.UserRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.procurex.security.JwtService;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@IsolatedMySqlIntegrationTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdEmails = new ArrayList<>();

    @BeforeEach
    void seedAuthenticatedBidder() {
        IntegrationTestUserFixtures.ensureBidder(userRepository, passwordEncoder);
    }

    // 1. Unknown email must return 401.
    @Test
    void invalidEmailShouldReturn401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "unknown-user@example.com",
                                  "password": "WrongPassword123!"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    // 2. Incorrect password must return 401.
    @Test
    void incorrectPasswordShouldReturn401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "DefinitelyWrongPassword123!"
                                }
                                """.formatted(IntegrationTestUserFixtures.BIDDER_EMAIL)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    // 3. Public registration must create a BIDDER.
    @Test
    void registrationShouldCreateBidder() throws Exception {
        String email = "test-bidder-" + System.nanoTime()
                + "@example.com";
        createdEmails.add(email);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Registration Test Bidder",
                                  "email": "%s",
                                  "password": "TestPassword123!"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("BIDDER"));

        User savedUser = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new AssertionError("Registered user not found"));

        assertEquals(Role.BIDDER, savedUser.getRole());
    }

    // 4. Supplying role=OFFICER must not elevate privileges.
    @Test
    void registrationMustNotAllowOfficerRoleEscalation()
            throws Exception {

        String email = "test-role-" + System.nanoTime()
                + "@example.com";
        createdEmails.add(email);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Role Security Test",
                                  "email": "%s",
                                  "password": "TestPassword123!",
                                  "role": "OFFICER"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("BIDDER"));

        User savedUser = userRepository.findByEmail(email)
                .orElseThrow(() ->
                        new AssertionError("Registered user not found"));

        assertEquals(Role.BIDDER, savedUser.getRole());
    }

    // Clean up only users created by these tests.
    @AfterEach
    void cleanUpTestUsers() {
        for (String email : createdEmails) {
            userRepository.findByEmail(email).ifPresent(user -> {
                if (user.getRole() == Role.BIDDER) {
                    userRepository.delete(user);
                }
            });
        }

        createdEmails.clear();
    }


    @Autowired
    private JwtService jwtService;

    // 5. Successful login must return a JWT.
    @Test
    void successfulLoginShouldReturnJwtToken() throws Exception {
        MvcResult result = mockMvc.perform(
                        post("/api/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                    {
                                      "email": "%s",
                                      "password": "%s"
                                    }
                                    """.formatted(
                                        IntegrationTestUserFixtures.BIDDER_EMAIL,
                                        IntegrationTestUserFixtures.BIDDER_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.email")
                        .value(IntegrationTestUserFixtures.BIDDER_EMAIL))
                .andExpect(jsonPath("$.role").value("BIDDER"))
                .andReturn();

        String response = result.getResponse().getContentAsString();

        String token = com.jayway.jsonpath.JsonPath
                .read(response, "$.accessToken");

        org.junit.jupiter.api.Assertions.assertNotNull(token);
        org.junit.jupiter.api.Assertions.assertFalse(token.isBlank());
    }

    // 6. A valid JWT must access a protected endpoint.
    @Test
    void validJwtShouldAccessProtectedTenderEndpoint() throws Exception {
        User bidder = userRepository
                .findByEmail(IntegrationTestUserFixtures.BIDDER_EMAIL)
                .orElseThrow(() ->
                        new AssertionError("Test bidder not found"));

        String token = jwtService.generateToken(bidder);

        mockMvc.perform(get("/api/tenders")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

}

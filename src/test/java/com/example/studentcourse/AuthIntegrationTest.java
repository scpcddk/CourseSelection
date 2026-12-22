package com.example.studentcourse;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private record CsrfSession(
            MockHttpSession session,
            String headerName,
            String token
    ) {}

    private CsrfSession getCsrfSession() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);

        assertNotNull(session);

        String body = result.getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(body);

        String headerName = json.required("headerName").asString();
        String token = json.required("token").asString();

        assertFalse(headerName.isBlank());
        assertFalse(token.isBlank());

        return new CsrfSession(session,headerName,token);
    }

    private Long createTestAdmin(String username, String password) {
        assertTrue(TestTransaction.isActive());

        String passwordHash = passwordEncoder.encode(password);

        jdbc.update("""
            INSERT INTO app_user
                (username, password_hash, account_status)
            VALUES (?, ?, 1)
            """, username, passwordHash);

        Long userId = jdbc.queryForObject("""
            SELECT id FROM app_user WHERE username = ?
            """, Long.class, username);

        assertNotNull(userId);

        jdbc.update("""
            INSERT INTO app_user_role
                (user_id, role_code)
            VALUES (?, 'ADMIN')
            """, userId);

        jdbc.update("""
            INSERT INTO app_user_role_log
                (user_id, role_code, action, operator_id, reason)
            VALUES (?, 'ADMIN', 'GRANT', NULL, '初始化测试管理员')
            """, userId);

        return userId;

    }

    @BeforeEach
    void verifyTestDatabase() {
        assertEquals("course_selection_test",
                jdbc.queryForObject("SELECT DATABASE()", String.class));
    }

    @Test
    void rejectsAnonymousAdminRequest() throws Exception {
        mockMvc.perform(get("/api/v1/admin/students/1"))
                .andExpect(status().is(401));
    }

    @Test
    void anonymousSessionCannotAccessAdmin() throws Exception {
        CsrfSession csrf = getCsrfSession();

        mockMvc.perform(get("/api/v1/admin/students/1").session(csrf.session()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void adminCanLogin() throws Exception {
        String username = "test-admin-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long userId = createTestAdmin(username,password);

        CsrfSession csrf = getCsrfSession();

        String oldSessionId = csrf.session().getId();

        String body = objectMapper.writeValueAsString(Map.of("username",username,"password",password));

        mockMvc.perform(post("/api/v1/auth/login")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(200))
                .andExpect(jsonPath("$.data.activeRole").value("ADMIN"))
                .andExpect(jsonPath("$.data.principal.userId").value(userId));

        assertNotEquals(oldSessionId,csrf.session().getId());

        mockMvc.perform(get("/api/v1/admin/students/1").session(csrf.session()))
                .andExpect(status().is(200))
                .andExpect(jsonPath("$.id").value(1));
    }
}

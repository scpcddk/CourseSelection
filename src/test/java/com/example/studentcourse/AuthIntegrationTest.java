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
import org.springframework.transaction.support.TransactionTemplate;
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

    @Autowired
    private TransactionTemplate transactionTemplate;

    private record CsrfSession(
            MockHttpSession session,
            String headerName,
            String token
    ) {}

    private CsrfSession getCsrfSession() throws Exception {
        return getCsrfSession(null);
    }

    /** 登录后需携带原会话重新获取 CSRF 令牌。 */
    private CsrfSession getCsrfSession(MockHttpSession existingSession) throws Exception {
        var request = get("/api/v1/auth/csrf");
        if (existingSession != null) {
            request.session(existingSession);
        }

        MvcResult result = mockMvc.perform(request)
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

        return new CsrfSession(session, headerName, token);
    }

    private int readStudentStatus(Long studentId) {
        return jdbc.queryForObject("""
                SELECT enrollment_status
                FROM student
                WHERE id = ?
                """, Integer.class, studentId);
    }

    private int countStudentEvents(Long studentId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM student_status_event
                WHERE student_id = ?
                """, Integer.class, studentId);
    }

    private Long createTestUser(String username, String password, String role) {
        assertTrue(TestTransaction.isActive());

        Long teacherId = null;
        if ("TEACHER".equals(role)) {
            String teacherNo = UUID.randomUUID().toString().replace("-", "");

            jdbc.update("""
                    INSERT INTO teacher (teacher_no, name)
                    VALUES (?, '临时测试教师')
                    """, teacherNo);

            teacherId = jdbc.queryForObject("""
                    SELECT id FROM teacher WHERE teacher_no = ?
                    """, Long.class, teacherNo);
        } else if (!"ADMIN".equals(role)) {
            throw new IllegalArgumentException("不支持的测试角色");
        }

        String passwordHash = passwordEncoder.encode(password);

        jdbc.update("""
            INSERT INTO app_user
                (username, password_hash, teacher_id, account_status)
            VALUES (?, ?, ?, 1)
            """, username, passwordHash, teacherId);

        Long userId = jdbc.queryForObject("""
            SELECT id FROM app_user WHERE username = ?
            """, Long.class, username);

        assertNotNull(userId);

        jdbc.update("""
            INSERT INTO app_user_role
                (user_id, role_code)
            VALUES (?, ?)
            """, userId, role);

        jdbc.update("""
            INSERT INTO app_user_role_log
                (user_id, role_code, action, operator_id, reason)
            VALUES (?, ?, 'GRANT', NULL, '初始化测试账号')
            """, userId, role);

        return userId;
    }

    private void revokeAdminRole(Long userId, Long operatorId) {
        assertTrue(TestTransaction.isActive());
        assertNotEquals(userId, operatorId);

        int rows = jdbc.update("""
                DELETE FROM app_user_role
                WHERE user_id = ?
                  AND role_code = 'ADMIN'
                """, userId);

        assertEquals(1, rows);

        jdbc.update("""
                INSERT INTO app_user_role_log
                    (user_id, role_code, action, operator_id, reason)
                VALUES (?, 'ADMIN', 'REVOKE', ?, '管理员撤权测试')
                """, userId, operatorId);
    }

    /** 撤权测试会主动提交事务，结束后需单独清理这两个临时账号及其关联数据。 */
    private void cleanupTestAdmins(
            Long userId, String username,
            Long operatorId, String operatorName) {

        if (TestTransaction.isActive()) {
            TestTransaction.flagForRollback();
            TestTransaction.end();
        }

        verifyTestDatabase();

        transactionTemplate.executeWithoutResult(status -> {
            Integer count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM app_user
                    WHERE (id = ? AND username = ?)
                       OR (id = ? AND username = ?)
                    """, Integer.class, userId, username, operatorId, operatorName);

            assertEquals(2, count);

            jdbc.update("""
                    DELETE FROM app_user_role_log
                    WHERE user_id IN (?, ?)
                    """, userId, operatorId);

            jdbc.update("""
                    DELETE FROM app_user_role
                    WHERE user_id IN (?, ?)
                    """, userId, operatorId);

            int rows = jdbc.update("""
                    DELETE FROM app_user
                    WHERE (id = ? AND username = ?)
                       OR (id = ? AND username = ?)
                    """, userId, username, operatorId, operatorName);

            assertEquals(2, rows);
        });

        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM app_user
                WHERE id IN (?, ?)
                """, Integer.class, userId, operatorId));

        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM app_user_role
                WHERE user_id IN (?, ?)
                """, Integer.class, userId, operatorId));

        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM app_user_role_log
                WHERE user_id IN (?, ?) OR operator_id IN (?, ?)
                """, Integer.class, userId, operatorId, userId, operatorId));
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

    private MockHttpSession login(
            String username,
            String password,
            Long userId,
            String expectedRole
    ) throws Exception {
        CsrfSession csrf = getCsrfSession();

        String oldSessionId = csrf.session().getId();

        String body = objectMapper.writeValueAsString(
                Map.of("username", username, "password", password)
        );

        mockMvc.perform(post("/api/v1/auth/login")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value(expectedRole))
                .andExpect(jsonPath("$.data.principal.userId").value(userId));

        assertNotEquals(oldSessionId, csrf.session().getId());
        return csrf.session();
    }

    @Test
    @Transactional
    void adminCanLogin() throws Exception {
        String username = "test-admin-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long userId = createTestUser(username, password, "ADMIN");

        MockHttpSession session = login(username, password, userId, "ADMIN");

        mockMvc.perform(get("/api/v1/admin/students/1")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @Transactional
    void teacherCannotAccessAdmin() throws Exception {
        String username = "test-teacher-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();

        Long userId = createTestUser(username,password,"TEACHER");
        MockHttpSession session = login(username,password,userId,"TEACHER");
        mockMvc.perform(get("/api/v1/admin/students/1").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void revokedAdminCannotAccessWithOldSession() throws Exception {

        String username = "test-admin-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();

        String operatorName = "test-operator-" + UUID.randomUUID();
        String operatorPassword = UUID.randomUUID().toString();

        Long userId = createTestUser(username, password, "ADMIN");

        Long operatorId = createTestUser(
                operatorName, operatorPassword, "ADMIN");

        TestTransaction.flagForCommit();
        TestTransaction.end();

        try {
            MockHttpSession session = login(username, password, userId, "ADMIN");

            mockMvc.perform(get("/api/v1/admin/students/1")
                            .session(session))
                    .andExpect(status().isOk());

            TestTransaction.start();

            // 撤权必须先提交，再用原会话访问，避免同一事务读到自身未提交的修改。
            revokeAdminRole(userId, operatorId);

            TestTransaction.flagForCommit();
            TestTransaction.end();

            mockMvc.perform(get("/api/v1/admin/students/1").session(session))
                    .andExpect(status().isForbidden());

            CsrfSession csrf = getCsrfSession(session);
            Long studentId = 1L;
            int oldStatus = readStudentStatus(studentId);
            int oldCount = countStudentEvents(studentId);
            assertTrue(oldStatus == 1 || oldStatus == 3);

            String newStatus = oldStatus == 1 ? "SUSPENDED" : "NORMAL";
            String body = objectMapper.writeValueAsString(
                    Map.of("newStatus", newStatus, "reason", "撤权后的越权操作测试")
            );

            TestTransaction.start();
            mockMvc.perform(post("/api/v1/admin/students/{id}/status-changes", studentId)
                            .session(session)
                            .header(csrf.headerName(), csrf.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isForbidden());

            // 先查库再回滚，否则回滚可能掩盖越权写入。
            assertEquals(oldStatus, readStudentStatus(studentId));
            assertEquals(oldCount, countStudentEvents(studentId));

            TestTransaction.flagForRollback();
            TestTransaction.end();

        } finally {
            cleanupTestAdmins(
                    userId,username,operatorId,operatorName
            );
        }
    }
}

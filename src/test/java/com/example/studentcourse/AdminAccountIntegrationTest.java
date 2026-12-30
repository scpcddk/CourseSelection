package com.example.studentcourse;

import com.example.studentcourse.account.AdminAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
class AdminAccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminAccountService adminAccountService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private record CsrfSession(MockHttpSession session, String headerName, String token) {}

    private record TempAdmin(Long userId, String username, String password) {}

    @BeforeEach
    void verifyTestDatabase() {
        assertEquals("course_selection_test",
                jdbc.queryForObject("SELECT DATABASE()", String.class));
    }

    @Test
    @Transactional
    void adminCanCreateAccountAndNewUserCanLoginAndConflictsAreRejected() throws Exception {
        TempAdmin admin = createTempAdmin();
        MockHttpSession adminSession = login(admin.username(), admin.password(), "ADMIN");
        CsrfSession adminCsrf = getCsrfSession(adminSession);

        String newUsername = "created-admin-" + UUID.randomUUID().toString().substring(0, 8);
        String newPassword = "Password#2026";

        // 1. 创建纯管理员账号成功（201，不暴露密码哈希）
        MvcResult createResult = mockMvc.perform(post("/api/v1/admin/accounts")
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", newUsername,
                                "password", newPassword,
                                "roles", List.of("ADMIN")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(newUsername))
                .andExpect(jsonPath("$.accountStatus").value("ENABLED"))
                .andExpect(jsonPath("$.roles", containsInAnyOrder("ADMIN")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        long createdId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .required("id").longValue();

        // 校验数据库存的是强散列而非明文，且记录了初始化 GRANT 流水
        String storedHash = jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, createdId);
        assertNotEquals(newPassword, storedHash);
        assertTrue(passwordEncoder.matches(newPassword, storedHash));

        // 2. 新建账号可直接走真实登录接口
        login(newUsername, newPassword, "ADMIN");

        // 3. 重复用户名创建返回 409 CONFLICT
        mockMvc.perform(post("/api/v1/admin/accounts")
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", newUsername,
                                "password", newPassword,
                                "roles", List.of("ADMIN")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 4. 互斥角色组合（STUDENT + ADMIN）返回 409 ROLE_ASSIGNMENT_CONFLICT
        mockMvc.perform(post("/api/v1/admin/accounts")
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "conflict-" + UUID.randomUUID().toString().substring(0, 8),
                                "password", newPassword,
                                "roles", List.of("STUDENT", "ADMIN")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_ASSIGNMENT_CONFLICT"));
    }

    /** 验收决策文档 §1.1 的核心履历：教师任职 GRANT -> 重复 GRANT 幂等 -> 卸任 REVOKE -> 再次任职 GRANT。 */
    @Test
    @Transactional
    void grantRevokeRegrantLifecycleRecordsExactAuditLogsAndRejectsProfileMismatch() throws Exception {
        TempAdmin admin = createTempAdmin();
        MockHttpSession adminSession = login(admin.username(), admin.password(), "ADMIN");
        CsrfSession adminCsrf = getCsrfSession(adminSession);

        // 创建绑了教师档案的普通教师账号
        Long teacherId = createTempTeacher();
        String teacherUsername = "t-role-" + UUID.randomUUID().toString().substring(0, 8);
        MvcResult createTeacherAccount = mockMvc.perform(post("/api/v1/admin/accounts")
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", teacherUsername,
                                "password", "Teacher#2026",
                                "teacherId", teacherId,
                                "roles", List.of("TEACHER")))))
                .andExpect(status().isCreated())
                .andReturn();
        long targetUserId = objectMapper.readTree(createTeacherAccount.getResponse().getContentAsString())
                .required("id").longValue();

        // 1. 首次授予 ADMIN
        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", targetUserId)
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "ADMIN",
                                "action", "GRANT",
                                "reason", "首次兼任教务管理员"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER", "ADMIN")));

        // 2. 重复授予 ADMIN：幂等返回 200，不追加重复流水
        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", targetUserId)
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "ADMIN",
                                "action", "GRANT",
                                "reason", "重复点击"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER", "ADMIN")));

        // 3. 卸任撤销 ADMIN
        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", targetUserId)
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "ADMIN",
                                "action", "REVOKE",
                                "reason", "卸任教务职务"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER")));

        // 4. 再次任职重新授予 ADMIN
        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", targetUserId)
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "ADMIN",
                                "action", "GRANT",
                                "reason", "再次兼任教务管理员"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER", "ADMIN")));

        // 核对 ADMIN 角色变更流水严格为 GRANT -> REVOKE -> GRANT 共 3 条且操作人为 admin
        List<String> adminActions = jdbc.queryForList("""
                SELECT action
                FROM app_user_role_log
                WHERE user_id = ? AND role_code = 'ADMIN' AND operator_id = ?
                ORDER BY id ASC
                """, String.class, targetUserId, admin.userId());
        assertEquals(List.of("GRANT", "REVOKE", "GRANT"), adminActions);

        // 5. 给绑定了教师档案的账号授予 STUDENT 角色被拒（409 ROLE_ASSIGNMENT_CONFLICT）
        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", targetUserId)
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "STUDENT",
                                "action", "GRANT",
                                "reason", "错误跨身份授权"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_ASSIGNMENT_CONFLICT"));
    }

    @Test
    @Transactional
    void adminCannotModifyOwnRolesOrDisableSelf() throws Exception {
        TempAdmin admin = createTempAdmin();
        MockHttpSession adminSession = login(admin.username(), admin.password(), "ADMIN");
        CsrfSession adminCsrf = getCsrfSession(adminSession);

        mockMvc.perform(post("/api/v1/admin/accounts/{id}/roles", admin.userId())
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "roleCode", "ADMIN",
                                "action", "REVOKE",
                                "reason", "尝试撤销自己"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));

        mockMvc.perform(patch("/api/v1/admin/accounts/{id}/status", admin.userId())
                        .session(adminCsrf.session())
                        .header(adminCsrf.headerName(), adminCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("accountStatus", "DISABLED"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));
    }

    @Test
    @Transactional
    void disablingAccountImmediatelyBlocksExistingSession() throws Exception {
        TempAdmin operator = createTempAdmin();
        TempAdmin target = createTempAdmin();

        MockHttpSession operatorSession = login(operator.username(), operator.password(), "ADMIN");
        CsrfSession operatorCsrf = getCsrfSession(operatorSession);

        MockHttpSession targetSessionForAdminRoute = login(target.username(), target.password(), "ADMIN");
        MockHttpSession targetSessionForAuthRoutes = login(target.username(), target.password(), "ADMIN");
        CsrfSession targetCsrf = getCsrfSession(targetSessionForAuthRoutes);

        // 停用前目标会话正常访问 /me 和管理接口
        mockMvc.perform(get("/api/v1/me").session(targetCsrf.session()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/students").session(targetSessionForAdminRoute))
                .andExpect(status().isOk());

        // 管理员停用目标账号
        mockMvc.perform(patch("/api/v1/admin/accounts/{id}/status", target.userId())
                        .session(operatorCsrf.session())
                        .header(operatorCsrf.headerName(), operatorCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("accountStatus", "DISABLED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));

        // 经 ActiveAccountFilter 拦截：停用后无论访问 /admin/**、/switch-role 还是 /me 均统一返 401
        mockMvc.perform(get("/api/v1/admin/students").session(targetSessionForAdminRoute))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(targetCsrf.session())
                        .header(targetCsrf.headerName(), targetCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "ADMIN"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/api/v1/me").session(targetCsrf.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    /** 跨表事务回滚验证（不加测试级 @Transactional）：写流水外键失败时，app_user_role 的授予必须一并回滚。 */
    @Test
    void roleChangeRollsBackUserRoleWhenLogInsertFails() {
        long missingOperatorId = -1L;
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE id = ?", Integer.class, missingOperatorId));

        Long teacherId = createTempTeacher();
        String username = "rollback-role-" + UUID.randomUUID().toString().substring(0, 8);
        Long userId = null;

        try {
            jdbc.update("""
                    INSERT INTO app_user (username, password_hash, teacher_id, account_status)
                    VALUES (?, ?, ?, 1)
                    """, username, passwordEncoder.encode("Temp#2026"), teacherId);
            userId = jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", Long.class, username);
            assertNotNull(userId);
            jdbc.update("INSERT INTO app_user_role (user_id, role_code) VALUES (?, 'TEACHER')", userId);

            Long targetUserId = userId;
            var failure = assertThrows(DataIntegrityViolationException.class,
                    () -> adminAccountService.changeRole(
                            targetUserId, "ADMIN", "GRANT", "流水外键回滚测试", missingOperatorId));
            var sqlError = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
            assertEquals("23000", sqlError.getSQLState());
            int errorCode = sqlError.getErrorCode();
            assertTrue(errorCode == 1216 || errorCode == 1452, sqlError::getMessage);

            // 事务已回滚：app_user_role 中不应存在 ADMIN，app_user_role_log 也为 0
            assertEquals(0, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM app_user_role
                    WHERE user_id = ? AND role_code = 'ADMIN'
                    """, Integer.class, targetUserId));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT COUNT(*) FROM app_user_role_log
                    WHERE user_id = ?
                    """, Integer.class, targetUserId));
        } finally {
            if (userId != null) {
                jdbc.update("DELETE FROM app_user_role_log WHERE user_id = ?", userId);
                jdbc.update("DELETE FROM app_user_role WHERE user_id = ?", userId);
                jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
            }
            jdbc.update("DELETE FROM teacher WHERE id = ?", teacherId);
        }

        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE username = ?", Integer.class, username));
    }

    private Long createTempTeacher() {
        String teacherNo = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO teacher (teacher_no, name) VALUES (?, '账号测试教师')", teacherNo);
        Long id = jdbc.queryForObject("SELECT id FROM teacher WHERE teacher_no = ?", Long.class, teacherNo);
        assertNotNull(id);
        return id;
    }

    private TempAdmin createTempAdmin() {
        String username = "test-adm-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, account_status)
                VALUES (?, ?, 1)
                """, username, passwordEncoder.encode(password));
        Long userId = jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", Long.class, username);
        assertNotNull(userId);
        jdbc.update("INSERT INTO app_user_role (user_id, role_code) VALUES (?, 'ADMIN')", userId);
        jdbc.update("""
                INSERT INTO app_user_role_log (user_id, role_code, action, operator_id, reason)
                VALUES (?, 'ADMIN', 'GRANT', NULL, '账号管理测试初始化')
                """, userId);
        return new TempAdmin(userId, username, password);
    }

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
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String headerName = json.required("headerName").asString();
        String token = json.required("token").asString();
        assertFalse(headerName.isBlank());
        assertFalse(token.isBlank());
        return new CsrfSession(session, headerName, token);
    }

    private MockHttpSession login(String username, String password, String expectedRole) throws Exception {
        CsrfSession csrf = getCsrfSession(null);
        String oldSessionId = csrf.session().getId();
        mockMvc.perform(post("/api/v1/auth/login")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value(expectedRole));
        assertNotEquals(oldSessionId, csrf.session().getId());
        return csrf.session();
    }
}

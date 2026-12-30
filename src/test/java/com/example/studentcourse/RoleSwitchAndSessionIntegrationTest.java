package com.example.studentcourse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
@Transactional
class RoleSwitchAndSessionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private record CsrfSession(MockHttpSession session, String headerName, String token) {}

    private record TempAccount(Long userId, String username, String password, Long teacherId) {}

    @BeforeEach
    void verifyTestDatabase() {
        assertEquals("course_selection_test",
                jdbc.queryForObject("SELECT DATABASE()", String.class));
    }

    @Test
    void teacherAdminCanSwitchRolesAndAdminAccessChangesImmediately() throws Exception {
        TempAccount account = createTempUser(List.of("TEACHER", "ADMIN"), true);

        // 1. 教师兼管理员登录默认进入 TEACHER，符合 ACC-04
        MockHttpSession session = login(account.username(), account.password(), "TEACHER");

        // 2. GET /api/v1/me 返回最新概况与全部已授角色，且不泄露密码哈希
        mockMvc.perform(get("/api/v1/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(account.userId()))
                .andExpect(jsonPath("$.username").value(account.username()))
                .andExpect(jsonPath("$.teacherId").value(account.teacherId()))
                .andExpect(jsonPath("$.activeRole").value("TEACHER"))
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER", "ADMIN")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        // 3. 当前处于 TEACHER 视图，访问管理接口返回 403 ACCESS_DENIED
        mockMvc.perform(get("/api/v1/admin/students").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 4. 切换为 ADMIN，同一会话立刻可访问管理接口
        CsrfSession csrf = getCsrfSession(session);
        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value("ADMIN"))
                .andExpect(jsonPath("$.data.roles", containsInAnyOrder("TEACHER", "ADMIN")));

        mockMvc.perform(get("/api/v1/admin/students").session(csrf.session()))
                .andExpect(status().isOk());

        // 5. 切回 TEACHER，管理接口立刻再次被拒
        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "TEACHER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value("TEACHER"));

        mockMvc.perform(get("/api/v1/admin/students").session(csrf.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void rejectsSwitchingToUngrantedRoleWithoutChangingCurrentSession() throws Exception {
        TempAccount account = createTempUser(List.of("TEACHER", "ADMIN"), true);
        MockHttpSession session = login(account.username(),account.password(),"TEACHER");
        CsrfSession csrf = getCsrfSession(session);
        // 先切到已授予的 ADMIN 角色
        mockMvc.perform(post("/api/v1/auth/switch-role")
                .session(csrf.session())
                .header(csrf.headerName(), csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("activeRole", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value("ADMIN"))
                .andExpect(jsonPath("$.data.roles",containsInAnyOrder("ADMIN","TEACHER")));
        // 尝试切换到未授予的 STUDENT：返回 403 ROLE_NOT_GRANTED，且不修改原会话角色
        mockMvc.perform(post("/api/v1/auth/switch-role").session(csrf.session()).header(csrf.headerName(), csrf.token()).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(Map.of("activeRole", "STUDENT"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_GRANTED"));

        // 原会话仍保持 ADMIN 且管理接口继续放行
        mockMvc.perform(get("/api/v1/me").session(csrf.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRole").value("ADMIN"));

        mockMvc.perform(get("/api/v1/admin/students").session(csrf.session()))
                .andExpect(status().isOk());

    }

    /** 当前活跃角色 ADMIN 被撤销后，/me 返回剩余角色与 activeRole=null，并允许切回 TEACHER。 */
    @Test
    void meReturnsNullActiveRoleAfterCurrentRoleRevokedAndAllowsSwitchingBack() throws Exception {
        TempAccount account = createTempUser(List.of("TEACHER", "ADMIN"), true);
        MockHttpSession session = login(account.username(), account.password(), "TEACHER");
        CsrfSession csrf = getCsrfSession(session);

        // 先切到 ADMIN
        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value("ADMIN"));

        // 模拟管理员撤销其 ADMIN 角色，仅保留 TEACHER
        jdbc.update("DELETE FROM app_user_role WHERE user_id = ? AND role_code = 'ADMIN'", account.userId());

        // /me 不再撒谎返回已被撤销的 ADMIN，而是返回剩余角色与 activeRole=null
        mockMvc.perform(get("/api/v1/me").session(csrf.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("TEACHER")))
                .andExpect(jsonPath("$.activeRole").value(nullValue()));

        // 允许切回仍有效的 TEACHER，切完后 /me 恢复 activeRole="TEACHER"
        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "TEACHER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value("TEACHER"));

        mockMvc.perform(get("/api/v1/me").session(csrf.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRole").value("TEACHER"));
    }

    @Test
    void logoutInvalidatesSessionImmediately() throws Exception {
        TempAccount account = createTempUser(List.of("ADMIN"), false);
        MockHttpSession session = login(account.username(), account.password(), "ADMIN");

        mockMvc.perform(get("/api/v1/me").session(session))
                .andExpect(status().isOk());

        CsrfSession csrf = getCsrfSession(session);
        mockMvc.perform(post("/api/v1/auth/logout")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token()))
                .andExpect(status().isNoContent());

        // 登出后沿用旧会话访问受保护接口一律 401
        mockMvc.perform(get("/api/v1/me").session(csrf.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/api/v1/admin/students").session(csrf.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void rejectsAnonymousAccessToMeAndSwitchRole() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        CsrfSession csrf = getCsrfSession(null);
        mockMvc.perform(post("/api/v1/auth/switch-role")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("activeRole", "ADMIN"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    private TempAccount createTempUser(List<String> roles, boolean withTeacherProfile) {
        String username = "test-role-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long teacherId = null;
        if (withTeacherProfile) {
            String teacherNo = UUID.randomUUID().toString().replace("-", "");
            jdbc.update("INSERT INTO teacher (teacher_no, name) VALUES (?, '多角色测试教师')", teacherNo);
            teacherId = jdbc.queryForObject("SELECT id FROM teacher WHERE teacher_no = ?", Long.class, teacherNo);
        }
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, teacher_id, account_status)
                VALUES (?, ?, ?, 1)
                """, username, passwordEncoder.encode(password), teacherId);
        Long userId = jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", Long.class, username);
        assertNotNull(userId);
        for (String role : roles) {
            jdbc.update("INSERT INTO app_user_role (user_id, role_code) VALUES (?, ?)", userId, role);
            jdbc.update("""
                    INSERT INTO app_user_role_log (user_id, role_code, action, operator_id, reason)
                    VALUES (?, ?, 'GRANT', NULL, '多角色切换测试初始化')
                    """, userId, role);
        }
        return new TempAccount(userId, username, password, teacherId);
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

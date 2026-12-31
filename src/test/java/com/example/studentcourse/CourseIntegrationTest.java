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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
@Transactional
class CourseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private record CsrfSession(MockHttpSession session, String headerName, String token) {}

    @BeforeEach
    void verifyTestDatabase() {
        assertEquals("course_selection_test",
                jdbc.queryForObject("SELECT DATABASE()", String.class));
    }

    @Test
    void createCourseDefaultsToUnrestrictedAndValidatesCreditBoundaries() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        String code = "C-" + randomTag();

        // 1. 省略 eligibility 默认双不限，合法半学分 1.5 通过
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", code,
                                "courseName", "数据结构",
                                "credits", new BigDecimal("1.5")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.courseCode").value(code))
                .andExpect(jsonPath("$.courseName").value("数据结构"))
                .andExpect(jsonPath("$.credits").value(1.5))
                .andExpect(jsonPath("$.status").value("ENABLED"))
                .andExpect(jsonPath("$.usedForSection").value(false))
                .andExpect(jsonPath("$.eligibility.allMajorsAllowed").value(true))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds.length()").value(0))
                .andExpect(jsonPath("$.eligibility.allEntryYearsAllowed").value(true))
                .andExpect(jsonPath("$.eligibility.allowedEntryYears.length()").value(0));

        // 2. 边界值 0.5 与 99.5 均合法
        for (String validCredit : List.of("0.5", "99.5")) {
            mockMvc.perform(post("/api/v1/admin/courses")
                            .session(admin.session())
                            .header(admin.headerName(), admin.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "courseCode", "C-" + randomTag(),
                                    "courseName", "边界课程-" + validCredit,
                                    "credits", new BigDecimal(validCredit)))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.credits").value(Double.parseDouble(validCredit)));
        }

        // 3. 重复课程编号 -> 409 CONFLICT
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", code,
                                "courseName", "重复编号课程",
                                "credits", new BigDecimal("2.0")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 4. 非法学分（0、非 0.5 倍数、超 99.5）-> 400 INVALID_ARGUMENT
        for (String invalidCredit : List.of("0", "1.2", "1.501", "100.0")) {
            mockMvc.perform(post("/api/v1/admin/courses")
                            .session(admin.session())
                            .header(admin.headerName(), admin.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "courseCode", "C-" + randomTag(),
                                    "courseName", "非法学分课程",
                                    "credits", new BigDecimal(invalidCredit)))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));
        }
    }

    @Test
    void eligibilityConfigEnforcesTd08MatrixDeduplicationAndForeignKeyChecks() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        long majorA = insertTempMajor("计算机科学");
        long majorB = insertTempMajor("软件工程");
        long minMajorId = Math.min(majorA, majorB);
        long maxMajorId = Math.max(majorA, majorB);

        // 1. false + 乱序重复列表 -> 201，自动去重升序并写入两张子表
        MvcResult created = mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "编译原理",
                                "credits", new BigDecimal("3.0"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", false,
                                        "allowedMajorIds", List.of(maxMajorId, minMajorId, maxMajorId),
                                        "allEntryYearsAllowed", false,
                                        "allowedEntryYears", List.of(2026, 2024, 2024))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eligibility.allMajorsAllowed").value(false))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds.length()").value(2))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds[0]").value(minMajorId))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds[1]").value(maxMajorId))
                .andExpect(jsonPath("$.eligibility.allEntryYearsAllowed").value(false))
                .andExpect(jsonPath("$.eligibility.allowedEntryYears.length()").value(2))
                .andExpect(jsonPath("$.eligibility.allowedEntryYears[0]").value(2024))
                .andExpect(jsonPath("$.eligibility.allowedEntryYears[1]").value(2026))
                .andReturn();

        long courseId = objectMapper.readTree(created.getResponse().getContentAsString()).required("id").longValue();
        assertEquals(2L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM course_allowed_major WHERE course_id = ?", Long.class, courseId));
        assertEquals(2L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM course_allowed_entry_year WHERE course_id = ?", Long.class, courseId));

        // 2. false + 空列表 -> 201（TD-08 允许，语义为暂不向任何学生开放）
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "待开放选修课",
                                "credits", new BigDecimal("1.0"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", false,
                                        "allowedMajorIds", List.of(),
                                        "allEntryYearsAllowed", false,
                                        "allowedEntryYears", List.of())))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eligibility.allMajorsAllowed").value(false))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds.length()").value(0));

        // 3. true + 非空专业列表 -> 400 ELIGIBILITY_CONFIG_CONFLICT
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "冲突专业配置",
                                "credits", new BigDecimal("2.0"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", true,
                                        "allowedMajorIds", List.of(minMajorId),
                                        "allEntryYearsAllowed", true,
                                        "allowedEntryYears", List.of())))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ELIGIBILITY_CONFIG_CONFLICT"));

        // 4. true + 非空年级列表 -> 400 ELIGIBILITY_CONFIG_CONFLICT
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "冲突年级配置",
                                "credits", new BigDecimal("2.0"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", true,
                                        "allowedMajorIds", List.of(),
                                        "allEntryYearsAllowed", true,
                                        "allowedEntryYears", List.of(2025))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ELIGIBILITY_CONFIG_CONFLICT"));

        // 5. 不存在的专业 ID -> 400 INVALID_ARGUMENT
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "无效专业课程",
                                "credits", new BigDecimal("2.0"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", false,
                                        "allowedMajorIds", List.of(999999999L),
                                        "allEntryYearsAllowed", true,
                                        "allowedEntryYears", List.of())))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        // 6. 超出范围的入学年级 -> 400 INVALID_ARGUMENT
        for (int badYear : List.of(1899, 3000)) {
            mockMvc.perform(post("/api/v1/admin/courses")
                            .session(admin.session())
                            .header(admin.headerName(), admin.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "courseCode", "C-" + randomTag(),
                                    "courseName", "非法年级课程",
                                    "credits", new BigDecimal("2.0"),
                                    "eligibility", Map.of(
                                            "allMajorsAllowed", true,
                                            "allowedMajorIds", List.of(),
                                            "allEntryYearsAllowed", false,
                                            "allowedEntryYears", List.of(badYear))))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));
        }
    }

    @Test
    void updateCourseAllowsCreditChangeBeforeFreezeAndBlocksAfterUsedForSection() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        long majorId = insertTempMajor("人工智能");
        long courseId = createSimpleCourse(admin, "C-" + randomTag(), "操作系统", new BigDecimal("2.0"));

        // 1. 未冻结（used_for_section = 0）：允许修改学分、名称与选课范围
        mockMvc.perform(patch("/api/v1/admin/courses/{courseId}", courseId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseName", "操作系统原理",
                                "credits", new BigDecimal("2.5"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", false,
                                        "allowedMajorIds", List.of(majorId),
                                        "allEntryYearsAllowed", false,
                                        "allowedEntryYears", List.of(2025))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseName").value("操作系统原理"))
                .andExpect(jsonPath("$.credits").value(2.5))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds[0]").value(majorId))
                .andExpect(jsonPath("$.eligibility.allowedEntryYears[0]").value(2025));

        // 2. 模拟该课程已用于创建教学班（CRS-02 触发学分冻结）
        assertEquals(1, jdbc.update("UPDATE course SET used_for_section = 1 WHERE id = ?", courseId));

        // 3. 冻结后尝试修改学分为 3.0 -> 409 CONFLICT，且库中学分保持 2.5
        mockMvc.perform(patch("/api/v1/admin/courses/{courseId}", courseId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "credits", new BigDecimal("3.0")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        BigDecimal dbCredits = jdbc.queryForObject("SELECT credits FROM course WHERE id = ?", BigDecimal.class, courseId);
        assertEquals(0, new BigDecimal("2.5").compareTo(dbCredits));

        // 4. 冻结后提交等价学分 2.50，同时改名并切回“双不限” -> 200，旧白名单子表清空
        mockMvc.perform(patch("/api/v1/admin/courses/{courseId}", courseId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseName", "操作系统（新版）",
                                "credits", new BigDecimal("2.50"),
                                "eligibility", Map.of(
                                        "allMajorsAllowed", true,
                                        "allowedMajorIds", List.of(),
                                        "allEntryYearsAllowed", true,
                                        "allowedEntryYears", List.of())))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseName").value("操作系统（新版）"))
                .andExpect(jsonPath("$.credits").value(2.5))
                .andExpect(jsonPath("$.usedForSection").value(true))
                .andExpect(jsonPath("$.eligibility.allMajorsAllowed").value(true))
                .andExpect(jsonPath("$.eligibility.allowedMajorIds.length()").value(0));

        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM course_allowed_major WHERE course_id = ?", Long.class, courseId));
        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM course_allowed_entry_year WHERE course_id = ?", Long.class, courseId));
    }

    @Test
    void deactivateCourseIsIdempotentAndQuerySupportsFilteringPagination() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        String keyword = "算法-" + randomTag();
        String codeEnabled = "C-" + randomTag();
        String codeDisabled = "C-" + randomTag();

        createSimpleCourse(admin, codeEnabled, keyword + "-启用", new BigDecimal("3.0"));
        long disabledId = createSimpleCourse(admin, codeDisabled, keyword + "-停用", new BigDecimal("2.0"));

        // 首次停用 -> 200 DISABLED
        mockMvc.perform(post("/api/v1/admin/courses/{courseId}/deactivate", disabledId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        // 重复停用幂等 -> 仍为 200 DISABLED
        mockMvc.perform(post("/api/v1/admin/courses/{courseId}/deactivate", disabledId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        // 组合筛选：名称关键字 + DISABLED 只返回停用那门课
        mockMvc.perform(get("/api/v1/admin/courses")
                        .session(admin.session())
                        .param("courseName", keyword)
                        .param("status", "DISABLED")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(disabledId))
                .andExpect(jsonPath("$.items[0].status").value("DISABLED"));

        // 按课程编号精确查询 + 详情接口核对
        mockMvc.perform(get("/api/v1/admin/courses")
                        .session(admin.session())
                        .param("courseCode", codeEnabled))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].courseCode").value(codeEnabled));

        mockMvc.perform(get("/api/v1/admin/courses/{courseId}", disabledId)
                        .session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseCode").value(codeDisabled))
                .andExpect(jsonPath("$.status").value("DISABLED"));
    }

    @Test
    void rejectsAnonymousAndNonAdminAccess() throws Exception {
        mockMvc.perform(get("/api/v1/admin/courses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        CsrfSession teacher = loginAsTempUser("TEACHER");
        mockMvc.perform(post("/api/v1/admin/courses")
                        .session(teacher.session())
                        .header(teacher.headerName(), teacher.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", "C-" + randomTag(),
                                "courseName", "越权建课",
                                "credits", new BigDecimal("2.0")))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    private String randomTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private long insertTempMajor(String majorName) {
        String code = "M-" + randomTag();
        jdbc.update("INSERT INTO major (major_code, major_name, status) VALUES (?, ?, 1)", code, majorName);
        Long id = jdbc.queryForObject("SELECT id FROM major WHERE major_code = ?", Long.class, code);
        assertNotNull(id);
        return id;
    }

    private long createSimpleCourse(CsrfSession admin, String code, String name, BigDecimal credits) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/courses")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseCode", code,
                                "courseName", name,
                                "credits", credits))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).required("id").longValue();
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

    private CsrfSession loginAsTempUser(String role) throws Exception {
        String username = "test-course-" + role.toLowerCase() + "-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long teacherId = null;
        if ("TEACHER".equals(role)) {
            String teacherNo = UUID.randomUUID().toString().replace("-", "");
            jdbc.update("INSERT INTO teacher (teacher_no, name) VALUES (?, '课程权限测试教师')", teacherNo);
            teacherId = jdbc.queryForObject("SELECT id FROM teacher WHERE teacher_no = ?", Long.class, teacherNo);
        }
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, teacher_id, account_status)
                VALUES (?, ?, ?, 1)
                """, username, passwordEncoder.encode(password), teacherId);
        Long userId = jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", Long.class, username);
        assertNotNull(userId);
        jdbc.update("INSERT INTO app_user_role (user_id, role_code) VALUES (?, ?)", userId, role);
        jdbc.update("""
                INSERT INTO app_user_role_log (user_id, role_code, action, operator_id, reason)
                VALUES (?, ?, 'GRANT', NULL, '课程模块测试初始化')
                """, userId, role);

        CsrfSession loginCsrf = getCsrfSession(null);
        String oldSessionId = loginCsrf.session().getId();
        mockMvc.perform(post("/api/v1/auth/login")
                        .session(loginCsrf.session())
                        .header(loginCsrf.headerName(), loginCsrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value(role));
        assertNotEquals(oldSessionId, loginCsrf.session().getId());
        return getCsrfSession(loginCsrf.session());
    }
}

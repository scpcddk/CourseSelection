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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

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
class MajorAndTeacherIntegrationTest {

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

    /** 验收 CHG-097 / MAJ-02 / AT-77：允许同名不同编号重新开设，拒绝重复编号，支持条件分页查询。 */
    @Test
    void majorCreateSameNameReopenAndQueryWork() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        String tag = randomTag();
        String sharedName = "软件工程-" + tag;
        String code1 = "MAJ1-" + tag;
        String code2 = "MAJ2-" + tag;

        // 1. 创建专业 A
        mockMvc.perform(post("/api/v1/admin/majors")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "majorCode", code1,
                                "majorName", sharedName))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.majorCode").value(code1))
                .andExpect(jsonPath("$.majorName").value(sharedName))
                .andExpect(jsonPath("$.status").value("RECRUITING"));

        // 2. 同名不同编号重新开设 -> 201 成功
        mockMvc.perform(post("/api/v1/admin/majors")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "majorCode", code2,
                                "majorName", sharedName))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.majorCode").value(code2))
                .andExpect(jsonPath("$.majorName").value(sharedName));

        // 3. 重复编号 -> 409 CONFLICT
        mockMvc.perform(post("/api/v1/admin/majors")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "majorCode", code1,
                                "majorName", "另一个名称"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 4. 分页条件查询：按名称查出 2 条，按编号精确查出 1 条
        mockMvc.perform(get("/api/v1/admin/majors")
                        .session(admin.session())
                        .param("majorName", sharedName))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/v1/admin/majors")
                        .session(admin.session())
                        .param("majorCode", code2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].majorCode").value(code2));
    }

    /** 验收 CHG-097 / MAJ-01 / AT-76：暂停后禁新建学生、可恢复，撤销为终态不可逆且保留既有学生关联。 */
    @Test
    void majorStatusAllowsSuspendAndResumeButRevokedIsTerminal() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        long majorId = createMajorViaApi(admin, "MST-" + randomTag(), "状态流转测试专业");

        // 1. 暂停招生 -> 此时新增学生被拒（400）
        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SUSPENDED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        String studentNo = "2026" + ThreadLocalRandom.current().nextInt(1000, 9990);
        mockMvc.perform(post("/api/v1/admin/students")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "studentNo", studentNo,
                                "name", "停招拦截学生",
                                "majorId", majorId,
                                "entryYear", 2026))))
                .andExpect(status().isBadRequest());

        // 2. 恢复正常招生 -> 新增学生成功（201）
        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "RECRUITING"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECRUITING"));

        MvcResult createdStudent = mockMvc.perform(post("/api/v1/admin/students")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "studentNo", studentNo,
                                "name", "恢复后入学学生",
                                "majorId", majorId,
                                "entryYear", 2026))))
                .andExpect(status().isCreated())
                .andReturn();
        long studentId = objectMapper.readTree(createdStudent.getResponse().getContentAsString())
                .required("id").longValue();

        // 3. 撤销专业 -> 同状态幂等 200；尝试恢复或改暂停均返 409 CONFLICT
        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "REVOKED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));

        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "REVOKED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));

        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "RECRUITING"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(patch("/api/v1/admin/majors/{id}/status", majorId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SUSPENDED"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 已有学生仍保留原专业关联
        mockMvc.perform(get("/api/v1/admin/students/{id}", studentId).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.majorId").value(majorId));
    }

    @Test
    void teacherCreateQueryAndUpdateNameWork() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        String teacherNo = "T-" + randomTag();
        long teacherId = createTeacherViaApi(admin, teacherNo, "张老师");

        // 重复工号 -> 409
        mockMvc.perform(post("/api/v1/admin/teachers")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "teacherNo", teacherNo,
                                "name", "同名冲突老师"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // 局部改名
        mockMvc.perform(patch("/api/v1/admin/teachers/{id}", teacherId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "张教授"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("张教授"))
                .andExpect(jsonPath("$.teacherNo").value(teacherNo));

        // 条件分页查询
        mockMvc.perform(get("/api/v1/admin/teachers")
                        .session(admin.session())
                        .param("teacherNo", teacherNo)
                        .param("status", "ENABLED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("张教授"));
    }

    /** 验收 CHG-098 / ACC-05（V0.1 严格口径）：带班教师停用被拒，移交教学班后可停用并可重新启用。 */
    @Test
    void teacherDisableBlockedWhenAssignedToSectionAndAllowedAfterTransfer() throws Exception {
        CsrfSession admin = loginAsTempUser("ADMIN");
        long teacherAId = createTeacherViaApi(admin, "TA-" + randomTag(), "带班教师A");
        long teacherBId = createTeacherViaApi(admin, "TB-" + randomTag(), "接手教师B");
        long sectionId = bindTeacherToTempSection(teacherAId);

        // 1. 仍在带班时尝试停用 -> 409 CONFLICT，状态保持 ENABLED
        mockMvc.perform(patch("/api/v1/admin/teachers/{id}/status", teacherAId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DISABLED"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(get("/api/v1/admin/teachers/{id}", teacherAId)
                        .session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENABLED"));

        // 2. 移交教学班给教师 B 后，允许停用
        transferSection(sectionId, teacherBId);
        mockMvc.perform(patch("/api/v1/admin/teachers/{id}/status", teacherAId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DISABLED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        // 3. 停用后允许重新启用
        mockMvc.perform(patch("/api/v1/admin/teachers/{id}/status", teacherAId)
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "ENABLED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENABLED"));
    }

    @Test
    void rejectsNonAdminAccessToMajorAndTeacherEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/admin/majors"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/api/v1/admin/teachers"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        CsrfSession teacher = loginAsTempUser("TEACHER");
        mockMvc.perform(get("/api/v1/admin/majors").session(teacher.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/admin/teachers").session(teacher.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    private String randomTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private long createMajorViaApi(CsrfSession admin, String code, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/majors")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "majorCode", code,
                                "majorName", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).required("id").longValue();
    }

    private long createTeacherViaApi(CsrfSession admin, String teacherNo, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/admin/teachers")
                        .session(admin.session())
                        .header(admin.headerName(), admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "teacherNo", teacherNo,
                                "name", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).required("id").longValue();
    }

    /** 为指定教师创建一个临时草稿教学班并返回教学班 ID，用于验证 CHG-098 停用拦截。 */
    private long bindTeacherToTempSection(long teacherId) {
        String tag = randomTag();
        String courseCode = "C-" + tag;
        String semesterCode = "S-" + tag;

        jdbc.update("INSERT INTO course (course_code, course_name, credits) VALUES (?, '停用校验课程', 2.0)", courseCode);
        Long courseId = jdbc.queryForObject("SELECT id FROM course WHERE course_code = ?", Long.class, courseCode);
        assertNotNull(courseId);

        jdbc.update("INSERT INTO semester (semester_code, name, week1_start_date) VALUES (?, '停用校验学期', '2027-02-28')",
                semesterCode);
        Long semesterId = jdbc.queryForObject("SELECT id FROM semester WHERE semester_code = ?", Long.class, semesterCode);
        assertNotNull(semesterId);

        jdbc.update("""
                INSERT INTO course_section (section_code, course_id, semester_id, teacher_id, capacity)
                VALUES ('01', ?, ?, ?, 20)
                """, courseId, semesterId, teacherId);
        Long sectionId = jdbc.queryForObject("""
                SELECT id FROM course_section
                WHERE semester_id = ? AND course_id = ? AND section_code = '01'
                """, Long.class, semesterId, courseId);
        assertNotNull(sectionId);
        return sectionId;
    }

    private void transferSection(long sectionId, long newTeacherId) {
        int rows = jdbc.update("UPDATE course_section SET teacher_id = ? WHERE id = ?", newTeacherId, sectionId);
        assertEquals(1, rows);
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
        String username = "test-mt-" + role.toLowerCase() + "-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long teacherId = null;
        if ("TEACHER".equals(role)) {
            String teacherNo = UUID.randomUUID().toString().replace("-", "");
            jdbc.update("INSERT INTO teacher (teacher_no, name) VALUES (?, '权限测试教师')", teacherNo);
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
                VALUES (?, ?, 'GRANT', NULL, '专业教师测试初始化')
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

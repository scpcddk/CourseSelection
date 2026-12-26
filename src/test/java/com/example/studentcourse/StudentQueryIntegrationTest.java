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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mysql")
@Transactional
class StudentQueryIntegrationTest {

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

    private record TestStudent(
            Long id,
            String studentNo,
            String name,
            Long majorId,
            int entryYear
    ) {}

    @BeforeEach
    void verifyTestDatabase() {
        assertEquals("course_selection_test",
                jdbc.queryForObject("SELECT DATABASE()", String.class));
    }

    @Test
    void returnsPagedStudentsWithDefaultAndCustomPageSize() throws Exception {
        MockHttpSession adminSession = loginAsTempUser("ADMIN");
        Long majorId = createMajor("分页测试专业");
        int suffix = randomSuffix();

        TestStudent s1 = insertStudent("2025" + suffix, "分页学生甲", majorId, 2025, 1);
        TestStudent s2 = insertStudent("2026" + (suffix + 1), "分页学生乙", majorId, 2026, 3);
        TestStudent s3 = insertStudent("2026" + (suffix + 2), "分页学生丙", majorId, 2026, 2);

        // 默认 page=1, size=20，按 id asc 返回该专业全部 3 条并核对 6 个响应字段
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(s1.id()))
                .andExpect(jsonPath("$.items[0].studentNo").value(s1.studentNo()))
                .andExpect(jsonPath("$.items[0].name").value("分页学生甲"))
                .andExpect(jsonPath("$.items[0].majorId").value(majorId))
                .andExpect(jsonPath("$.items[0].entryYear").value(2025))
                .andExpect(jsonPath("$.items[0].enrollmentStatus").value("NORMAL"))
                .andExpect(jsonPath("$.items[1].id").value(s2.id()))
                .andExpect(jsonPath("$.items[1].enrollmentStatus").value("SUSPENDED"))
                .andExpect(jsonPath("$.items[2].id").value(s3.id()))
                .andExpect(jsonPath("$.items[2].enrollmentStatus").value("GRADUATED"));

        // 第 1 页，每页 2 条
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorId))
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(s1.id()))
                .andExpect(jsonPath("$.items[1].id").value(s2.id()));

        // 第 2 页，剩余 1 条
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorId))
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(s3.id()));

        // 超出总页数，返回空列表但保留 total 与 totalPages
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorId))
                        .param("page", "3")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void filtersByCombinedConditionsAndReturnsAllStatusesWhenOmitted() throws Exception {
        MockHttpSession adminSession = loginAsTempUser("ADMIN");
        Long majorA = createMajor("筛选专业A");
        Long majorB = createMajor("筛选专业B");
        int suffix = randomSuffix();
        String tag = "Filter" + suffix;

        TestStudent normalA = insertStudent("2026" + suffix, tag + "-在读", majorA, 2026, 1);
        TestStudent suspendedA = insertStudent("2026" + (suffix + 1), tag + "-休学", majorA, 2026, 3);
        insertStudent("2025" + (suffix + 2), tag + "-去年毕业", majorA, 2025, 2);
        insertStudent("2026" + (suffix + 3), tag + "-他专业", majorB, 2026, 1);

        // 省略 enrollmentStatus：查出该专业全部 3 种状态
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));

        // 学号精确匹配
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("studentNo", normalA.studentNo()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(normalA.id()));

        // 专业 + 入学年份 + 姓名模糊 + 学籍状态组合筛选
        mockMvc.perform(get("/api/v1/admin/students")
                        .session(adminSession)
                        .param("majorId", String.valueOf(majorA))
                        .param("entryYear", "2026")
                        .param("name", tag)
                        .param("enrollmentStatus", "SUSPENDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(suspendedA.id()))
                .andExpect(jsonPath("$.items[0].enrollmentStatus").value("SUSPENDED"));
    }

    @Test
    void rejectsInvalidQueryParametersWithBadRequest() throws Exception {
        MockHttpSession adminSession = loginAsTempUser("ADMIN");

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("studentNo", "202600"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.errors[0].field").value("studentNo"));

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("enrollmentStatus", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        mockMvc.perform(get("/api/v1/admin/students").session(adminSession).param("enrollmentStatus", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        // 路径参数类型不匹配（400）与目标学生不存在（404）均返回统一错误码
        mockMvc.perform(get("/api/v1/admin/students/abc").session(adminSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        mockMvc.perform(get("/api/v1/admin/students/999999999").session(adminSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void rejectsUnauthenticatedAndNonAdminRequests() throws Exception {
        mockMvc.perform(get("/api/v1/admin/students"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        MockHttpSession teacherSession = loginAsTempUser("TEACHER");
        mockMvc.perform(get("/api/v1/admin/students").session(teacherSession))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void studentMutationEndpointsReturnTypedStudentResponse() throws Exception {
        MockHttpSession adminSession = loginAsTempUser("ADMIN");
        CsrfSession csrf = getCsrfSession(adminSession);
        Long majorId = createMajor("响应回归专业");
        String studentNo = "2026" + randomSuffix();

        // 1. 新增学生
        String createBody = objectMapper.writeValueAsString(Map.of(
                "studentNo", studentNo,
                "name", "回归学生",
                "majorId", majorId,
                "entryYear", 2026
        ));
        MvcResult createResult = mockMvc.perform(post("/api/v1/admin/students")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.studentNo").value(studentNo))
                .andExpect(jsonPath("$.name").value("回归学生"))
                .andExpect(jsonPath("$.majorId").value(majorId))
                .andExpect(jsonPath("$.entryYear").value(2026))
                .andExpect(jsonPath("$.enrollmentStatus").value("NORMAL"))
                .andReturn();

        long createdId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .required("id").longValue();

        // 2. 按 ID 查询
        mockMvc.perform(get("/api/v1/admin/students/{id}", createdId).session(csrf.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId))
                .andExpect(jsonPath("$.enrollmentStatus").value("NORMAL"));

        // 3. 局部改名
        mockMvc.perform(patch("/api/v1/admin/students/{id}", createdId)
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "回归学生已改名"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId))
                .andExpect(jsonPath("$.name").value("回归学生已改名"));

        // 4. 学籍状态变更
        mockMvc.perform(post("/api/v1/admin/students/{id}/status-changes", createdId)
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "newStatus", "SUSPENDED",
                                "reason", "响应回归休学"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId))
                .andExpect(jsonPath("$.enrollmentStatus").value("SUSPENDED"));
    }

    private int randomSuffix() {
        return ThreadLocalRandom.current().nextInt(1000, 9990);
    }

    private Long createMajor(String name) {
        String code = "M-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.update("INSERT INTO major (major_code, major_name) VALUES (?, ?)", code, name);
        Long id = jdbc.queryForObject("SELECT id FROM major WHERE major_code = ?", Long.class, code);
        assertNotNull(id);
        return id;
    }

    private TestStudent insertStudent(String studentNo, String name, Long majorId, int entryYear, int status) {
        jdbc.update("""
                INSERT INTO student (student_no, name, major_id, entry_year, enrollment_status)
                VALUES (?, ?, ?, ?, ?)
                """, studentNo, name, majorId, entryYear, status);
        Long id = jdbc.queryForObject("SELECT id FROM student WHERE student_no = ?", Long.class, studentNo);
        assertNotNull(id);
        return new TestStudent(id, studentNo, name, majorId, entryYear);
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

    private MockHttpSession loginAsTempUser(String role) throws Exception {
        String username = "test-" + role.toLowerCase() + "-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        Long teacherId = null;
        if ("TEACHER".equals(role)) {
            String teacherNo = UUID.randomUUID().toString().replace("-", "");
            jdbc.update("INSERT INTO teacher (teacher_no, name) VALUES (?, '分页测试教师')", teacherNo);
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
                VALUES (?, ?, 'GRANT', NULL, '分页测试临时账号')
                """, userId, role);

        CsrfSession csrf = getCsrfSession(null);
        String oldSessionId = csrf.session().getId();
        mockMvc.perform(post("/api/v1/auth/login")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeRole").value(role));
        assertNotEquals(oldSessionId, csrf.session().getId());
        return csrf.session();
    }
}

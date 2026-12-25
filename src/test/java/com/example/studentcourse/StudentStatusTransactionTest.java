package com.example.studentcourse;

import com.example.studentcourse.student.Student;
import com.example.studentcourse.student.StudentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 让 Service 自行提交或回滚，再通过 JDBC 核对学生状态和流水。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("mysql")
class StudentStatusTransactionTest {

    private static final String TEST_STUDENT_NO = "20269991";
    private static final long MISSING_OPERATOR_ID = -1L;

    @Autowired
    private StudentService studentService;

    @Autowired
    private JdbcTemplate jdbc;

    private Long studentId;

    @BeforeEach
    void createStudent() {
        assertEquals("course_selection_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'student_status_event'
                """, Integer.class), "Install student_status_event in the test database first.");
        long majorId = jdbc.queryForObject(
                "SELECT id FROM major WHERE major_code = 'DEMO-CS'", Long.class);
        jdbc.update(
                "INSERT INTO student (student_no, name, major_id, entry_year) VALUES (?, ?, ?, ?)",
                TEST_STUDENT_NO, "Status transaction test", majorId, 2026);
        studentId = jdbc.queryForObject(
                "SELECT id FROM student WHERE student_no = ?", Long.class, TEST_STUDENT_NO);
    }

    @AfterEach
    void removeStudent() {
        if (studentId != null) {
            jdbc.update("DELETE FROM student_status_event WHERE student_id = ?", studentId);
            jdbc.update("DELETE FROM student WHERE id = ?", studentId);
        }
    }

    @Test
    void rollsBackStudentUpdateWhenEventInsertFails() {
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE id = ?", Integer.class, MISSING_OPERATOR_ID));
        assertEquals(1, readStatus());

        var failure = assertThrows(DataIntegrityViolationException.class,
                () -> studentService.changeEnrollmentStatus(
                        studentId, 3, "Rollback test", MISSING_OPERATOR_ID));
        var sqlError = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
        assertEquals("23000", sqlError.getSQLState());
        int errorCode = sqlError.getErrorCode();
        // 两种错误码均表示外键引用的父记录不存在。
        assertTrue(errorCode == 1216 || errorCode == 1452, sqlError::getMessage);
        if (errorCode == 1452) {
            assertTrue(sqlError.getMessage().contains("fk_student_status_event_app_user"));
        }

        assertEquals(1, readStatus());
        assertEquals(0, countEvents());
    }

    @Test
    void commitsStudentAndEventOnceWhenSameStatusIsResubmitted() {
        long operatorId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE username = 'demo-admin'", Long.class);
        String reason = "Suspension test";

        assertEquals(3, studentService.changeEnrollmentStatus(studentId, 3, reason, operatorId)
                .getEnrollmentStatus());
        assertEquals(3, readStatus());
        assertEquals(1, countEvents());
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_status_event
                WHERE student_id = ? AND old_status = 1 AND new_status = 3
                    AND operator_user_id = ? AND reason = ?
                """, Integer.class, studentId, operatorId, reason));

        assertEquals(3, studentService.changeEnrollmentStatus(studentId, 3, reason, operatorId)
                .getEnrollmentStatus());
        assertEquals(3, readStatus());
        assertEquals(1, countEvents());
    }

    /** STU-07：休学状态必须先复学才能毕业，直接毕业返回 409 且不改状态、不写流水。 */
    @Test
    void rejectsGraduationDorSuspendedStudent(){
        long operatorId = jdbc.queryForObject(
                "select id from app_user where username = 'demo-admin'",
                Long.class
        );
        studentService.changeEnrollmentStatus(
                studentId,3, "申请休学", operatorId
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> studentService.changeEnrollmentStatus(
                        studentId, 2, "申请毕业", operatorId
                )
        );

        assertEquals(HttpStatus.CONFLICT,exception.getStatusCode());
        assertEquals(3,readStatus());
        assertEquals(1,countEvents());

    }

    /** 双线程同时提交休学：行锁串行化后后进线程读到已提交的新状态，最终只写入一条流水。 */
    @Test
    void concurrentSuspensionCommitsSingleEvent() throws Exception{
        long operatorId = jdbc.queryForObject(
                "select id from app_user where username = 'demo-admin'", Long.class
        );

        // ready 拦住主线程，等两个工作线程都就位；start 拦住工作线程，由主线程统一放行。
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Student> task = () -> {
            ready.countDown();
            assertTrue(start.await(5, TimeUnit.SECONDS));

            return studentService.changeEnrollmentStatus(studentId, 3, "并发休学测试", operatorId);
        };

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Student> f1 = pool.submit(task);
            Future<Student> f2 = pool.submit(task);

            assertTrue(ready.await(5,TimeUnit.SECONDS));
            start.countDown();

            Student r1 = f1.get(10,TimeUnit.SECONDS);
            Student r2 = f2.get(10,TimeUnit.SECONDS);

            assertEquals(3, r1.getEnrollmentStatus());
            assertEquals(3, r2.getEnrollmentStatus());
         }

        assertEquals(3, readStatus());
        assertEquals(1, countEvents());
    }

    private int readStatus() {
        return jdbc.queryForObject(
                "SELECT enrollment_status FROM student WHERE id = ?", Integer.class, studentId);
    }

    private int countEvents() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM student_status_event WHERE student_id = ?", Integer.class, studentId);
    }
}

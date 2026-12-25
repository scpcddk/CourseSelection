package com.example.studentcourse.student;

import com.example.studentcourse.account.LoginIdentity;
import com.example.studentcourse.common.api.PageResult;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@Profile("mysql")
@RestController
@RequestMapping("/api/v1/admin/students")
public class StudentController {

    private final StudentService studentService;

    public StudentController(StudentService studentService) {
        this.studentService = studentService;
    }

    @PostMapping
    public ResponseEntity<StudentResponse> createStudent(@Valid @RequestBody CreateStudentRequest request) {
        Student created = studentService.createStudent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(StudentResponse.from(created));
    }

    @GetMapping("/{studentId}")
    public ResponseEntity<StudentResponse> getStudentById(@PathVariable("studentId") Long studentId) {
        Student student = studentService.getStudentById(studentId);
        return ResponseEntity.ok(StudentResponse.from(student));
    }

    @GetMapping
    public ResponseEntity<PageResult<StudentResponse>> queryStudents(
            @Valid @ModelAttribute StudentQueryRequest query
    ) {
        PageResult<Student> result = studentService.queryStudents(query);

        List<StudentResponse> items = result.items().stream().map(StudentResponse::from).toList();

        PageResult<StudentResponse> response = new PageResult<>(
                items,
                result.page(),
                result.size(),
                result.total(),
                result.totalPages()
        );

        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{studentId}")
    public ResponseEntity<StudentResponse> updateStudent(
            @PathVariable("studentId") Long studentId, @Valid @RequestBody UpdateStudentRequest request) {
        Student updated = studentService.updateStudent(studentId, request);
        return ResponseEntity.ok(StudentResponse.from(updated));
    }

    @PostMapping("/{studentId}/status-changes")
    public ResponseEntity<StudentResponse> changeEnrollmentStatus(
            @PathVariable("studentId") Long studentId,
            @Valid @RequestBody ChangeEnrollmentStatusRequest request,
            @AuthenticationPrincipal LoginIdentity identity) {
        // 审计操作人取自已认证的会话，不能由请求体指定。
        Student changed = studentService.changeEnrollmentStatus(studentId,request.getNewStatus(),request.getReason(),identity.userId());
        return ResponseEntity.ok(StudentResponse.from(changed));
    }

}

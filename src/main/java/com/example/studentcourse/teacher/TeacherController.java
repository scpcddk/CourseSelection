package com.example.studentcourse.teacher;

import com.example.studentcourse.common.api.PageResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Profile("mysql")
@RestController
@RequestMapping("/api/v1/admin/teachers")
@RequiredArgsConstructor
public class TeacherController {

    private final TeacherService teacherService;

    @PostMapping
    public ResponseEntity<TeacherResponse> createTeacher(@Valid @RequestBody CreateTeacherRequest request) {
        Teacher created = teacherService.createTeacher(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(TeacherResponse.from(created));
    }

    @GetMapping("/{teacherId}")
    public ResponseEntity<TeacherResponse> getTeacherById(@PathVariable("teacherId") Long teacherId) {
        return ResponseEntity.ok(TeacherResponse.from(teacherService.getTeacherById(teacherId)));
    }

    @GetMapping
    public ResponseEntity<PageResult<TeacherResponse>> queryTeachers(
            @Valid @ModelAttribute TeacherQueryRequest query) {
        PageResult<Teacher> result = teacherService.queryTeachers(query);
        List<TeacherResponse> items = result.items().stream().map(TeacherResponse::from).toList();
        return ResponseEntity.ok(new PageResult<>(
                items, result.page(), result.size(), result.total(), result.totalPages()));
    }

    @PatchMapping("/{teacherId}")
    public ResponseEntity<TeacherResponse> updateTeacher(
            @PathVariable("teacherId") Long teacherId,
            @Valid @RequestBody UpdateTeacherRequest request) {
        Teacher updated = teacherService.updateTeacher(teacherId, request);
        return ResponseEntity.ok(TeacherResponse.from(updated));
    }

    @PatchMapping("/{teacherId}/status")
    public ResponseEntity<TeacherResponse> updateStatus(
            @PathVariable("teacherId") Long teacherId,
            @Valid @RequestBody UpdateTeacherStatusRequest request) {
        Teacher updated = teacherService.updateStatus(teacherId, request.getStatus());
        return ResponseEntity.ok(TeacherResponse.from(updated));
    }
}

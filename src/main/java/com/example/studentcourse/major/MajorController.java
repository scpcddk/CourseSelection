package com.example.studentcourse.major;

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
@RequestMapping("/api/v1/admin/majors")
@RequiredArgsConstructor
public class MajorController {

    private final MajorService majorService;

    @PostMapping
    public ResponseEntity<MajorResponse> createMajor(@Valid @RequestBody CreateMajorRequest request) {
        Major created = majorService.createMajor(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(MajorResponse.from(created));
    }

    @GetMapping("/{majorId}")
    public ResponseEntity<MajorResponse> getMajorById(@PathVariable("majorId") Long majorId) {
        return ResponseEntity.ok(MajorResponse.from(majorService.getMajorById(majorId)));
    }

    @GetMapping
    public ResponseEntity<PageResult<MajorResponse>> queryMajors(
            @Valid @ModelAttribute MajorQueryRequest query) {
        PageResult<Major> result = majorService.queryMajors(query);
        List<MajorResponse> items = result.items().stream().map(MajorResponse::from).toList();
        return ResponseEntity.ok(new PageResult<>(
                items, result.page(), result.size(), result.total(), result.totalPages()));
    }

    @PatchMapping("/{majorId}/status")
    public ResponseEntity<MajorResponse> changeStatus(
            @PathVariable("majorId") Long majorId,
            @Valid @RequestBody UpdateMajorStatusRequest request) {
        Major updated = majorService.changeStatus(majorId, request.getStatus());
        return ResponseEntity.ok(MajorResponse.from(updated));
    }
}

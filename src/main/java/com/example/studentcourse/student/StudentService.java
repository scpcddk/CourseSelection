package com.example.studentcourse.student;

import com.example.studentcourse.common.api.PageResult;
import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import com.example.studentcourse.major.MajorMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class StudentService {

    private final MajorMapper majorMapper;
    private final StudentMapper studentMapper;
    private final StudentStatusEventMapper studentStatusEventMapper;
    private final Clock clock;

    @Transactional(rollbackFor = Exception.class)
    public Student createStudent(CreateStudentRequest request) {

        // 1. 校验学号前四位与入学年份是否一致
        String trimmedStudentNo = request.getStudentNo().trim();
        String entryYear = String.valueOf(request.getEntryYear());
        if (trimmedStudentNo.length() < 4 || !trimmedStudentNo.substring(0, 4).equals(entryYear)) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "学号前四位必须与入学年份一致");
        }

        // 2. 查询专业并校验招生状态（MAJ-01）
        Integer majorStatus = majorMapper.selectStatusByIdForUpdate(request.getMajorId());
        if (majorStatus == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "所属专业不存在");
        }
        if (!Integer.valueOf(1).equals(majorStatus)) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "该专业当前暂停招生或已撤销，无法新增学生");
        }

        // 3. 组装实体并转换学籍状态
        Student student = new Student();
        student.setStudentNo(trimmedStudentNo);
        student.setName(request.getName().trim());
        student.setMajorId(request.getMajorId());
        student.setEntryYear(request.getEntryYear());
        student.setEnrollmentStatus(resolveEnrollmentStatus(request.getEnrollmentStatus()));

        // 4. 写入数据库，自增 ID 会自动回填到 student.id；唯一约束冲突转换为 409 CONFLICT
        try {
            studentMapper.insert(student);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "学号已存在", ex);
        }
        return student;
    }

    private Integer resolveEnrollmentStatus(String rawStatus) {
        if (rawStatus == null) {
            return 1; // 省略或传 null 默认在读
        }
        if (rawStatus.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "enrollmentStatus 不能为空白字符串");
        }
        return switch (rawStatus.trim()) {
            case "NORMAL" -> 1;
            case "GRADUATED" -> 2;
            case "SUSPENDED" -> 3;
            case "WITHDRAWN" -> 4;
            default -> throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "未知的学籍状态: " + rawStatus);
        };
    }

    public Student getStudentById(Long studentId) {
        Student student = studentMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "学生不存在");
        }
        return student;
    }

    @Transactional
    public Student updateStudent(Long studentId, UpdateStudentRequest request) {
        String name = request.getName().trim();
        studentMapper.updateName(studentId, name);
        return getStudentById(studentId);
    }

    /** STU-07 规定休学后须先复学才能毕业，毕业和退学均为终态。 */
    private boolean isAllowedTransition(int oldStatus, int newStatus) {
        return switch (oldStatus) {
            case 1 -> newStatus == 2 || newStatus == 3 || newStatus == 4;
            case 3 -> newStatus == 1 || newStatus == 4;
            default -> false;
        };
    }

    @Transactional
    public Student changeEnrollmentStatus(
            Long studentId, String newStatus, String reason, Long operatorUserId) {
        if (newStatus == null || newStatus.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "目标学籍状态不能为空");
        }

        // 同类重载调用不会再次经过 Spring 代理，事务由当前入口开启。
        int statusCode = resolveEnrollmentStatus(newStatus);
        return changeEnrollmentStatus(studentId, statusCode, reason, operatorUserId);
    }

    @Transactional
    public Student changeEnrollmentStatus(Long studentId, int newStatus, String reason, Long operatorUserId) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "变更原因不能为空");
        }
        String trimmedReason = reason.trim();

        // 先锁定学生行，再用锁定后的状态判断能否变更并生成流水。
        Student student = studentMapper.selectByIdForUpdate(studentId);
        if (student == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "学生不存在");
        }

        int oldStatus = student.getEnrollmentStatus();
        // 重提当前状态时直接返回，避免重复写入学籍流水。
        if (oldStatus == newStatus) {
            return student;
        }

        if (!isAllowedTransition(oldStatus, newStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "不允许该学籍状态变更");
        }

        LocalDateTime changeAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        StudentStatusEvent event = new StudentStatusEvent(
                studentId, oldStatus, newStatus, trimmedReason, operatorUserId, changeAt);
        studentMapper.updateEnrollmentStatus(studentId, newStatus);
        studentStatusEventMapper.insert(event);

        student.setEnrollmentStatus(newStatus);
        return student;
    }

    public PageResult<Student> queryStudents(StudentQueryRequest query) {
        int page = query.getPage();
        int size = query.getSize();

        // 页码从 1 开始，乘法前转为 long 以免大页码溢出。
        long offset = (long) (page - 1) * size;

        // 查询时省略状态表示全部，不能沿用新增学生时默认在读的规则。
        Integer status = query.getEnrollmentStatus() == null
                ? null
                : resolveEnrollmentStatus(query.getEnrollmentStatus());

        long total = studentMapper.countByCondition(query, status);

        List<Student> items = studentMapper.selectPage(query, status, offset, size);

        long totalPages = Math.ceilDiv(total, size);

        return new PageResult<>(items, page, size, total, totalPages);
    }
}

package com.example.studentcourse.teacher;

import com.example.studentcourse.common.api.PageResult;
import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class TeacherService {

    private final TeacherMapper teacherMapper;

    @Transactional
    public Teacher createTeacher(CreateTeacherRequest request) {
        Teacher teacher = new Teacher();
        teacher.setTeacherNo(request.getTeacherNo().trim());
        teacher.setName(request.getName().trim());
        teacher.setStatus(1);

        try {
            teacherMapper.insert(teacher);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "教师工号已存在", ex);
        }
        return teacher;
    }

    public Teacher getTeacherById(Long teacherId) {
        Teacher teacher = teacherMapper.selectById(teacherId);
        if (teacher == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "教师不存在");
        }
        return teacher;
    }

    public PageResult<Teacher> queryTeachers(TeacherQueryRequest query) {
        int page = query.getPage();
        int size = query.getSize();
        long offset = (long) (page - 1) * size;
        Integer status = query.getStatus() == null ? null : resolveStatus(query.getStatus());

        long total = teacherMapper.countByCondition(query, status);
        List<Teacher> items = teacherMapper.selectPage(query, status, offset, size);
        long totalPages = Math.ceilDiv(total, size);
        return new PageResult<>(items, page, size, total, totalPages);
    }

    @Transactional
    public Teacher updateTeacher(Long teacherId, UpdateTeacherRequest request) {
        Teacher teacher = teacherMapper.selectById(teacherId);
        if (teacher == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "教师不存在");
        }
        String trimmedName = request.getName().trim();
        teacherMapper.updateName(teacherId, trimmedName);
        teacher.setName(trimmedName);
        return teacher;
    }

    /**
     * 启停教师（CHG-098 / ACC-05）：V0.1 严格口径下，若仍负责任一教学班则拒绝停用。
     */
    @Transactional
    public Teacher updateStatus(Long teacherId, String rawStatus) {
        int newStatus = resolveStatus(rawStatus);

        Teacher teacher = teacherMapper.selectByIdForUpdate(teacherId);
        if (teacher == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "教师不存在");
        }
        if (Integer.valueOf(newStatus).equals(teacher.getStatus())) {
            return teacher;
        }
        if (newStatus == 2 && teacherMapper.existsAssignedSection(teacherId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "该教师仍负责未结束的教学班，请先移交授课后再停用");
        }

        teacherMapper.updateStatus(teacherId, newStatus);
        teacher.setStatus(newStatus);
        return teacher;
    }

    private int resolveStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "教师状态不能为空");
        }
        return switch (rawStatus.trim()) {
            case "ENABLED" -> 1;
            case "DISABLED" -> 2;
            default -> throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "未知的教师状态: " + rawStatus);
        };
    }
}

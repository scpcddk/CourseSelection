package com.example.studentcourse.major;

import com.example.studentcourse.common.api.PageResult;
import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class MajorService {

    private final MajorMapper majorMapper;

    @Transactional
    public Major createMajor(CreateMajorRequest request) {
        Major major = new Major();
        major.setMajorCode(request.getMajorCode().trim());
        major.setMajorName(request.getMajorName().trim());
        major.setStatus(1);

        try {
            majorMapper.insert(major);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "专业编号已存在", ex);
        }
        return major;
    }

    public Major getMajorById(Long majorId) {
        Major major = majorMapper.selectById(majorId);
        if (major == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "专业不存在");
        }
        return major;
    }

    public PageResult<Major> queryMajors(MajorQueryRequest query) {
        int page = query.getPage();
        int size = query.getSize();
        long offset = (long) (page - 1) * size;
        Integer status = query.getStatus() == null ? null : resolveStatus(query.getStatus());

        long total = majorMapper.countByCondition(query, status);
        List<Major> items = majorMapper.selectPage(query, status, offset, size);
        long totalPages = Math.ceilDiv(total, size);
        return new PageResult<>(items, page, size, total, totalPages);
    }

    /**
     * 变更专业招生状态（CHG-097 / MAJ-01）：暂停可恢复，已撤销（3）为终态不可逆。
     */
    @Transactional
    public Major changeStatus(Long majorId, String rawStatus) {
        int newStatus = resolveStatus(rawStatus);

        // 与 StudentService.createStudent 锁定同一专业行，避免停招/撤销与新增学生并发冲突。
        Major major = majorMapper.selectByIdForUpdate(majorId);
        if (major == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "专业不存在");
        }
        if (Integer.valueOf(newStatus).equals(major.getStatus())) {
            return major;
        }
        if (Integer.valueOf(3).equals(major.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "已撤销的专业为终态，不可恢复或变更");
        }

        majorMapper.updateStatus(majorId, newStatus);
        major.setStatus(newStatus);
        return major;
    }

    private int resolveStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "专业状态不能为空");
        }
        return switch (rawStatus.trim()) {
            case "RECRUITING" -> 1;
            case "SUSPENDED" -> 2;
            case "REVOKED" -> 3;
            default -> throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "未知的专业状态: " + rawStatus);
        };
    }
}

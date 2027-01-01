package com.example.studentcourse.course;

import com.example.studentcourse.common.api.PageResult;
import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class CourseService {

    private static final BigDecimal MIN_CREDITS = new BigDecimal("0.5");
    private static final BigDecimal MAX_CREDITS = new BigDecimal("99.5");
    private static final BigDecimal CREDIT_STEP = new BigDecimal("0.5");

    private final CourseMapper courseMapper;

    private record NormalizedEligibility(
            boolean allMajorsAllowed,
            List<Long> allowedMajorIds,
            boolean allEntryYearsAllowed,
            List<Integer> allowedEntryYears
    ) {}

    @Transactional
    public CourseResponse createCourse(CreateCourseRequest request) {
        BigDecimal normalizedCredits = validateAndNormalizeCredits(request.getCredits());
        NormalizedEligibility eligibility = validateAndNormalizeEligibility(request.getEligibility());

        Course course = new Course();
        course.setCourseCode(request.getCourseCode().trim());
        course.setCourseName(request.getCourseName().trim());
        course.setCredits(normalizedCredits);
        course.setStatus(1);
        course.setUsedForSection(0);
        course.setAllMajorsAllowed(eligibility.allMajorsAllowed() ? 1 : 0);
        course.setAllEntryYearsAllowed(eligibility.allEntryYearsAllowed() ? 1 : 0);

        try {
            courseMapper.insert(course);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "课程编号已存在", ex);
        }

        if (!eligibility.allowedMajorIds().isEmpty()) {
            courseMapper.insertAllowedMajors(course.getId(), eligibility.allowedMajorIds());
        }
        if (!eligibility.allowedEntryYears().isEmpty()) {
            courseMapper.insertAllowedEntryYears(course.getId(), eligibility.allowedEntryYears());
        }

        return CourseResponse.from(course, eligibility.allowedMajorIds(), eligibility.allowedEntryYears());
    }

    public CourseResponse getCourseById(Long courseId) {
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "课程不存在");
        }
        return toFullResponse(course);
    }

    public PageResult<CourseResponse> queryCourses(CourseQueryRequest query) {
        int page = query.getPage();
        int size = query.getSize();
        long offset = (long) (page - 1) * size;
        Integer status = query.getStatus() == null ? null : resolveStatus(query.getStatus());

        long total = courseMapper.countByCondition(query, status);
        List<Course> courses = courseMapper.selectPage(query, status, offset, size);
        List<CourseResponse> items = courses.stream().map(this::toFullResponse).toList();
        long totalPages = Math.ceilDiv(total, size);
        return new PageResult<>(items, page, size, total, totalPages);
    }

    @Transactional
    public CourseResponse updateCourse(Long courseId, UpdateCourseRequest request) {
        Course course = courseMapper.selectByIdForUpdate(courseId);
        if (course == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "课程不存在");
        }

        if (request.getCourseName() != null) {
            if (request.getCourseName().isBlank()) {
                throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "课程名称不能为空白字符串");
            }
            course.setCourseName(request.getCourseName().trim());
        }

        // CRS-02 / CHG-104：已有已发布教学班的课程学分已冻结，禁止修改为不同数值；原样提交相同学分时放行。
        if(request.getCredits() != null) {
            BigDecimal normalizedCredits = validateAndNormalizeCredits(request.getCredits());
            if (Integer.valueOf(1).equals(course.getUsedForSection()) && normalizedCredits.compareTo(course.getCredits()) != 0){
                throw new BusinessException(ErrorCode.CONFLICT,"该课程已有已发布教学班，学分已冻结不可修改");
            }
            course.setCredits(normalizedCredits);
        }

        List<Long> allowedMajorIds;
        List<Integer> allowedEntryYears;
        if (request.getEligibility() != null) {
            NormalizedEligibility eligibility = validateAndNormalizeEligibility(request.getEligibility());
            course.setAllMajorsAllowed(eligibility.allMajorsAllowed() ? 1 : 0);
            course.setAllEntryYearsAllowed(eligibility.allEntryYearsAllowed() ? 1 : 0);

            // 先清空旧白名单，再写入新白名单（均在当前行锁事务内）。
            courseMapper.deleteAllowedMajors(courseId);
            courseMapper.deleteAllowedEntryYears(courseId);
            if (!eligibility.allowedMajorIds().isEmpty()) {
                courseMapper.insertAllowedMajors(courseId, eligibility.allowedMajorIds());
            }
            if (!eligibility.allowedEntryYears().isEmpty()) {
                courseMapper.insertAllowedEntryYears(courseId, eligibility.allowedEntryYears());
            }
            allowedMajorIds = eligibility.allowedMajorIds();
            allowedEntryYears = eligibility.allowedEntryYears();
        } else {
            allowedMajorIds = courseMapper.selectAllowedMajorIds(courseId);
            allowedEntryYears = courseMapper.selectAllowedEntryYears(courseId);
        }

        courseMapper.updateCourse(
                courseId,
                course.getCourseName(),
                course.getCredits(),
                course.getAllMajorsAllowed(),
                course.getAllEntryYearsAllowed()
        );
        return CourseResponse.from(course, allowedMajorIds, allowedEntryYears);
    }

    @Transactional
    public CourseResponse deactivateCourse(Long courseId) {
        Course course = courseMapper.selectByIdForUpdate(courseId);
        if (course == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "课程不存在");
        }
        if (!Integer.valueOf(2).equals(course.getStatus())) {
            courseMapper.updateStatus(courseId, 2);
            course.setStatus(2);
        }
        return toFullResponse(course);
    }

    /**
     * CHG-099：校验学分在 0.5 ~ 99.5 之间且为 0.5 的整数倍，并规范为 1 位小数。
     */
    private BigDecimal validateAndNormalizeCredits(BigDecimal credits) {
        if (credits == null) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "学分不能为空");
        }
        boolean inRange = credits.compareTo(MIN_CREDITS) >= 0 && credits.compareTo(MAX_CREDITS) <= 0;
        boolean validStep = credits.remainder(CREDIT_STEP).compareTo(BigDecimal.ZERO) == 0;
        if ( !inRange || !validStep) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT,"学分必须为0.5到99.5之间且步长为0.5");
        }
        return credits.setScale(1,RoundingMode.UNNECESSARY);
    }

    /**
     * TD-08：校验专业与入学年级四项组合规则、专业 ID 存在性与年份范围。
     */
    private NormalizedEligibility validateAndNormalizeEligibility(CourseEligibilityRequest request) {
        if (request == null) {
            return new NormalizedEligibility(true,List.of(),true,List.of());
        }
        Boolean allMajors = Boolean.TRUE.equals(request.getAllMajorsAllowed());
        Boolean allYears = Boolean.TRUE.equals(request.getAllEntryYearsAllowed());

        List<Long> majorIds = distinctSortedLongs(request.getAllowedMajorIds());
        List<Integer> entryYears = distinctSortedInts(request.getAllowedEntryYears());
        // TD-08：标记“不限”时不能同时附带非空允许列表。
        if (allMajors && !majorIds.isEmpty()) {
            throw new BusinessException(ErrorCode.ELIGIBILITY_CONFIG_CONFLICT, "不限专业时不能同时指定允许专业列表");
        }
        if (allYears && !entryYears.isEmpty()) {
            throw new BusinessException(ErrorCode.ELIGIBILITY_CONFIG_CONFLICT, "不限入学年级时不能同时指定允许年级列表");
        }
        if(!majorIds.isEmpty() && courseMapper.countExistingMajors(majorIds) != majorIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT,"存在不存在的专业ID");
        }
        for (Integer year : entryYears) {
            if (year < 1900 || year > 2999) {
                throw new BusinessException(ErrorCode.INVALID_ARGUMENT,"入学年级超出合法范围");
            }
        }
        return new NormalizedEligibility(allMajors,majorIds,allYears,entryYears);
    }

    private CourseResponse toFullResponse(Course course) {
        List<Long> majorIds = courseMapper.selectAllowedMajorIds(course.getId());
        List<Integer> entryYears = courseMapper.selectAllowedEntryYears(course.getId());
        return CourseResponse.from(course, majorIds, entryYears);
    }

    private int resolveStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "课程状态不能为空");
        }
        return switch (rawStatus.trim()) {
            case "ENABLED" -> 1;
            case "DISABLED" -> 2;
            default -> throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "未知的课程状态: " + rawStatus);
        };
    }

    private List<Long> distinctSortedLongs(List<Long> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.stream().anyMatch(v -> v == null)) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "允许专业列表不能包含空值");
        }
        return raw.stream().distinct().sorted().toList();
    }

    private List<Integer> distinctSortedInts(List<Integer> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.stream().anyMatch(v -> v == null)) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "允许入学年级列表不能包含空值");
        }
        return raw.stream().distinct().sorted().toList();
    }
}

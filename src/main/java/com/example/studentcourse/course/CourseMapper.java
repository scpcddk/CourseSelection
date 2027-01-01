package com.example.studentcourse.course;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface CourseMapper {

    int insert(Course course);

    Course selectById(@Param("id") Long id);

    /** 修改课程或停用前加行锁，便于与首次建班冻结标记并发协调。 */
    Course selectByIdForUpdate(@Param("id") Long id);

    int updateCourse(
            @Param("id") Long id,
            @Param("courseName") String courseName,
            @Param("credits") BigDecimal credits,
            @Param("allMajorsAllowed") int allMajorsAllowed,
            @Param("allEntryYearsAllowed") int allEntryYearsAllowed
    );

    int updateStatus(@Param("id") Long id, @Param("status") int status);

    /** M02 首次发布教学班课表同事务置位已发布标记，永久冻结学分（CRS-02 / CHG-104）。 */
    int markUsedForSection(@Param("id") Long id);

    long countByCondition(@Param("query") CourseQueryRequest query, @Param("status") Integer status);

    List<Course> selectPage(
            @Param("query") CourseQueryRequest query,
            @Param("status") Integer status,
            @Param("offset") long offset,
            @Param("size") int size
    );

    List<Long> selectAllowedMajorIds(@Param("courseId") Long courseId);

    List<Integer> selectAllowedEntryYears(@Param("courseId") Long courseId);

    int deleteAllowedMajors(@Param("courseId") Long courseId);

    int deleteAllowedEntryYears(@Param("courseId") Long courseId);

    int insertAllowedMajors(@Param("courseId") Long courseId, @Param("majorIds") List<Long> majorIds);

    int insertAllowedEntryYears(@Param("courseId") Long courseId, @Param("entryYears") List<Integer> entryYears);

    long countExistingMajors(@Param("majorIds") List<Long> majorIds);
}

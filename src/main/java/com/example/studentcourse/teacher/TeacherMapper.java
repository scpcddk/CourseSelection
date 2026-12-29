package com.example.studentcourse.teacher;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface TeacherMapper {

    int insert(Teacher teacher);

    Teacher selectById(@Param("id") Long id);

    /** 变更教师状态前加行锁，便于与后续建班和更换教师操作协调。 */
    Teacher selectByIdForUpdate(@Param("id") Long id);

    int updateName(@Param("id") Long id, @Param("name") String name);

    int updateStatus(@Param("id") Long id, @Param("status") int status);

    /** CHG-098 V0.1 过渡口径：检查该教师当前是否仍负责任一教学班。 */
    boolean existsAssignedSection(@Param("teacherId") Long teacherId);

    long countByCondition(@Param("query") TeacherQueryRequest query, @Param("status") Integer status);

    List<Teacher> selectPage(
            @Param("query") TeacherQueryRequest query,
            @Param("status") Integer status,
            @Param("offset") long offset,
            @Param("size") int size
    );
}

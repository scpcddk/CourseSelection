package com.example.studentcourse.student;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StudentMapper {

    long countStudents();

    long countByCondition(
            @Param("query") StudentQueryRequest query,
            @Param("status") Integer status
    );

    /** status 为转换后的学籍码，offset 为跳过的记录数。 */
    List<Student> selectPage(
            @Param("query") StudentQueryRequest query,
            @Param("status") Integer status,
            @Param("offset") long offset,
            @Param("size") int size
    );

    int insert(Student student);

    Student selectById(@Param("studentId") Long studentId);

    Student selectByIdForUpdate(@Param("studentId") Long studentId);

    int updateName(@Param("studentId") Long studentId, @Param("name") String name);

    int updateEnrollmentStatus(@Param("studentId") Long studentId, @Param("newStatus") int newStatus);
}

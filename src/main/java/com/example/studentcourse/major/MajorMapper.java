package com.example.studentcourse.major;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface MajorMapper {

    /**
     * 按专业ID查询招生状态（1=正常招生，其他=暂停招生或已撤销）
     */
    Integer selectStatusById(@Param("id") Long id);

    /**
     * 加行锁查询专业状态，防止并发停招导致的脏写（MAJ-01）
     */
    Integer selectStatusByIdForUpdate(@Param("id") Long id);

    int insert(Major major);

    Major selectById(@Param("id") Long id);

    /** 变更专业状态前加行锁，与新增学生时对同一专业行的锁协调串行化。 */
    Major selectByIdForUpdate(@Param("id") Long id);

    int updateStatus(@Param("id") Long id, @Param("status") int status);

    long countByCondition(@Param("query") MajorQueryRequest query, @Param("status") Integer status);

    List<Major> selectPage(
            @Param("query") MajorQueryRequest query,
            @Param("status") Integer status,
            @Param("offset") long offset,
            @Param("size") int size
    );
}

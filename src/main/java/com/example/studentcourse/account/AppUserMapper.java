package com.example.studentcourse.account;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Set;

@Mapper
public interface AppUserMapper {

    AppUser selectByUsername(@Param("username") String username);

    AppUser selectProfileById(@Param("userId") Long userId);

    AppUser selectByIdForUpdate(@Param("userId") Long userId);

    Integer selectAccountStatusById(@Param("userId") Long userId);

    Set<String> selectRolesByUserId(@Param("userId") Long userId);

    boolean existsStudentById(@Param("studentId") Long studentId);

    boolean existsTeacherById(@Param("teacherId") Long teacherId);

    int insertUser(AppUser user);

    int updateAccountStatus(@Param("userId") Long userId, @Param("status") int status);

    int insertUserRole(
            @Param("userId") Long userId,
            @Param("roleCode") String roleCode,
            @Param("createdAt") LocalDateTime createdAt
    );

    int deleteUserRole(@Param("userId") Long userId, @Param("roleCode") String roleCode);

    int insertRoleLog(AppUserRoleLog roleLog);
}

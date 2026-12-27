package com.example.studentcourse.account;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Set;

@Mapper
public interface AppUserMapper {

    AppUser selectByUsername(@Param("username") String username);

    AppUser selectProfileById(@Param("userId") Long userId);

    Integer selectAccountStatusById(@Param("userId") Long userId);

    Set<String> selectRolesByUserId(@Param("userId") Long userId);
}

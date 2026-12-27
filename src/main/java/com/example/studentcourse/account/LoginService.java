package com.example.studentcourse.account;

import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class LoginService{

    private final AppUserMapper appUserMapper;
    private final PasswordEncoder passwordEncoder;

    public Long verifyCredentials(String username, String rawPassword) {
        AppUser user = appUserMapper.selectByUsername(username);
        if (user == null || !Integer.valueOf(1).equals(user.getAccountStatus())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"登录失败");
        }
        if(!passwordEncoder.matches(rawPassword,user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录失败");
        }
        return user.getId();
    }

    public LoginIdentity authenticate(String username, String rawPassword) {
        Long userId = verifyCredentials(username,rawPassword);
        Set<String> roles = appUserMapper.selectRolesByUserId(userId);

        String activeRole;
        // 教师兼任管理员时默认进入教师角色，避免登录后直接使用管理权限。
        if(roles.size() == 1) {
            activeRole = roles.iterator().next();
        } else if (roles.equals(Set.of("TEACHER", "ADMIN"))) {
            activeRole = "TEACHER";
        } else {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号角色不可用");
        }

        return new LoginIdentity(userId, roles, activeRole);
    }

    public LoginIdentity switchRole(LoginIdentity currentIdentity, String targetRole) {
        if(currentIdentity == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        if(targetRole == null || targetRole.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT,"目标角色不能为空");
        }
        String normalizedRole = targetRole.trim();

        Integer status = appUserMapper.selectAccountStatusById(currentIdentity.userId());
        if(!Integer.valueOf(1).equals(status)) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED,"账号不存在或已停用");
        }

        Set<String> latestRoles = appUserMapper.selectRolesByUserId(currentIdentity.userId());
        if(! latestRoles.contains(normalizedRole)) {
            throw  new BusinessException(ErrorCode.ROLE_NOT_GRANTED);
        }
        return  new LoginIdentity(currentIdentity.userId(),latestRoles,normalizedRole);
    }

    /** 查询当前登录账号最新概况和有效角色，停用或已删除账号一律拒绝。 */
    public CurrentUserResponse getCurrentUser(LoginIdentity currentIdentity) {
        if (currentIdentity == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        AppUser user = appUserMapper.selectProfileById(currentIdentity.userId());
        if (user == null || !Integer.valueOf(1).equals(user.getAccountStatus())) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "账号不存在或已停用");
        }

        Set<String> latestRoles = appUserMapper.selectRolesByUserId(user.getId());
        return new CurrentUserResponse(
                user.getId(),
                user.getUsername(),
                user.getStudentId(),
                user.getTeacherId(),
                latestRoles,
                currentIdentity.activeRole()
        );
    }
}

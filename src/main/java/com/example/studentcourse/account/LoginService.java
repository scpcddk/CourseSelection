package com.example.studentcourse.account;

import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Set;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class LoginService {

    private final AppUserMapper appUserMapper;
    private final PasswordEncoder passwordEncoder;

    public Long verifyCredentials(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "登录失败");
        }
        AppUser user = appUserMapper.selectByUsername(username.trim());
        if (user == null || !Integer.valueOf(1).equals(user.getAccountStatus())) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "登录失败");
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "登录失败");
        }
        return user.getId();
    }

    public LoginIdentity authenticate(String username, String rawPassword) {
        Long userId = verifyCredentials(username, rawPassword);
        Set<String> roles = appUserMapper.selectRolesByUserId(userId);

        String activeRole;
        // 教师兼任管理员时默认进入教师角色，避免登录后直接使用管理权限。
        if (roles.size() == 1) {
            activeRole = roles.iterator().next();
        } else if (roles.equals(Set.of("TEACHER", "ADMIN"))) {
            activeRole = "TEACHER";
        } else {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "账号角色不可用");
        }

        return new LoginIdentity(userId, roles, activeRole);
    }

    /** 切换当前活跃角色前，须实时查库确认账号仍启用且目标角色仍处于有效授权中。 */
    public LoginIdentity switchRole(LoginIdentity currentIdentity, String targetRole) {
        if (currentIdentity == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        if (targetRole == null || targetRole.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "目标角色不能为空");
        }
        String normalizedRole = targetRole.trim();

        Integer status = appUserMapper.selectAccountStatusById(currentIdentity.userId());
        if (!Integer.valueOf(1).equals(status)) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "账号不存在或已停用");
        }

        Set<String> latestRoles = appUserMapper.selectRolesByUserId(currentIdentity.userId());
        if (!latestRoles.contains(normalizedRole)) {
            throw new BusinessException(ErrorCode.ROLE_NOT_GRANTED);
        }
        return new LoginIdentity(currentIdentity.userId(), latestRoles, normalizedRole);
    }

    /**
     * 查询当前登录账号最新概况和有效角色。
     * 若所有角色已被撤空则拒绝；若仅当前活跃角色被撤销但仍有其他角色，activeRole 返回 null 提示重新切换。
     */
    public CurrentUserResponse getCurrentUser(LoginIdentity currentIdentity) {
        if (currentIdentity == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        AppUser user = appUserMapper.selectProfileById(currentIdentity.userId());
        if (user == null || !Integer.valueOf(1).equals(user.getAccountStatus())) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED, "账号不存在或已停用");
        }

        Set<String> latestRoles = appUserMapper.selectRolesByUserId(user.getId());
        if (latestRoles.isEmpty()) {
            throw new BusinessException(ErrorCode.ACTIVE_ROLE_REQUIRED);
        }
        String effectiveActiveRole = latestRoles.contains(currentIdentity.activeRole())
                ? currentIdentity.activeRole()
                : null;

        return new CurrentUserResponse(
                user.getId(),
                user.getUsername(),
                user.getStudentId(),
                user.getTeacherId(),
                latestRoles,
                effectiveActiveRole
        );
    }
}

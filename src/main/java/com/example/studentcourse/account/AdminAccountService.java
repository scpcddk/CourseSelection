package com.example.studentcourse.account;

import com.example.studentcourse.common.error.BusinessException;
import com.example.studentcourse.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import static com.example.studentcourse.common.error.ErrorCode.INVALID_ARGUMENT;

@Profile("mysql")
@Service
@RequiredArgsConstructor
public class AdminAccountService {

    private static final Set<String> VALID_ROLES = Set.of("STUDENT", "TEACHER", "ADMIN");
    private static final Set<String> VALID_ACTIONS = Set.of("GRANT", "REVOKE");

    private final AppUserMapper appUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request, Long operatorUserId) {
        String username = request.getUsername().trim();
        Long studentId = request.getStudentId();
        Long teacherId = request.getTeacherId();

        if (studentId != null && teacherId != null) {
            throw new BusinessException(INVALID_ARGUMENT, "一个账号不能同时绑定学生和教师档案");
        }

        Set<String> normalizedRoles = normalizeAndValidateRoles(request.getRoles());
        validateRoleCombinationAndProfile(normalizedRoles, studentId, teacherId);

        if (studentId != null && !appUserMapper.existsStudentById(studentId)) {
            throw new BusinessException(INVALID_ARGUMENT, "绑定的学生档案不存在");
        }
        if (teacherId != null && !appUserMapper.existsTeacherById(teacherId)) {
            throw new BusinessException(INVALID_ARGUMENT, "绑定的教师档案不存在");
        }

        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setStudentId(studentId);
        user.setTeacherId(teacherId);
        user.setAccountStatus(1);

        try {
            appUserMapper.insertUser(user);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在或该档案已绑定其他账号", ex);
        }

        LocalDateTime now = nowUtc();
        for (String role : normalizedRoles) {
            appUserMapper.insertUserRole(user.getId(), role, now);
            appUserMapper.insertRoleLog(new AppUserRoleLog(
                    user.getId(), role, "GRANT", operatorUserId, now, "管理员创建账号初始化授权"
            ));
        }

        return AccountResponse.from(user, normalizedRoles);
    }

    /**
     * 授予或撤销账号角色（先锁目标账号，再核对规则、变更当前授权并写审计流水）。
     */
    @Transactional
    public AccountResponse changeRole(
            Long accountId,
            String rawRoleCode,
            String rawAction,
            String rawReason,
            Long operatorUserId
    ) {
        String roleCode = normalizeRole(rawRoleCode);
        String action = normalizeAction(rawAction);
        if (rawReason == null || rawReason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "变更原因不能为空");
        }
        String reason = rawReason.trim();

        // ACC-04：管理员不得修改自身账号的角色授权。
        if (accountId.equals(operatorUserId)) {
            throw new BusinessException(ErrorCode.SELF_APPROVAL_FORBIDDEN);
        }

        // 先锁定目标账号行，确保同一账号的并发角色变更串行化。
        AppUser user = appUserMapper.selectByIdForUpdate(accountId);
        if (user == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "账号不存在");
        }

        Set<String> currentRoles = new HashSet<>(appUserMapper.selectRolesByUserId(accountId));
        LocalDateTime now = nowUtc();

        switch (action) {
            case "GRANT" -> {
                if (currentRoles.contains(roleCode)) {
                    return AccountResponse.from(user, currentRoles);
                }
                Set<String> nextRoles = new HashSet<>(currentRoles);
                nextRoles.add(roleCode);
                validateRoleCombinationAndProfile(nextRoles, user.getStudentId(), user.getTeacherId());
                appUserMapper.insertUserRole(accountId, roleCode, now);
                appUserMapper.insertRoleLog(new AppUserRoleLog(
                        accountId, roleCode, "GRANT", operatorUserId, now, reason));
                return AccountResponse.from(user, nextRoles);
            }
            case "REVOKE" -> {
                if (!currentRoles.contains(roleCode)) {
                    return AccountResponse.from(user, currentRoles);
                }
                appUserMapper.deleteUserRole(accountId, roleCode);
                appUserMapper.insertRoleLog(new AppUserRoleLog(
                        accountId, roleCode, "REVOKE", operatorUserId, now, reason));
                currentRoles.remove(roleCode);
                return AccountResponse.from(user, currentRoles);
            }
            default -> throw new IllegalStateException("未处理的变更动作: " + action);
        }
    }

    @Transactional
    public AccountResponse updateAccountStatus(Long accountId, String rawStatus, Long operatorUserId) {
        int newStatus = switch (rawStatus.trim()) {
            case "ENABLED" -> 1;
            case "DISABLED" -> 2;
            default -> throw new BusinessException(INVALID_ARGUMENT, "未知账号状态: " + rawStatus);
        };

        if (accountId.equals(operatorUserId)) {
            throw new BusinessException(ErrorCode.SELF_APPROVAL_FORBIDDEN, "不能修改自己当前账号的启停状态");
        }

        AppUser user = appUserMapper.selectByIdForUpdate(accountId);
        if (user == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "账号不存在");
        }

        if (!Integer.valueOf(newStatus).equals(user.getAccountStatus())) {
            appUserMapper.updateAccountStatus(accountId, newStatus);
            user.setAccountStatus(newStatus);
        }

        Set<String> roles = appUserMapper.selectRolesByUserId(accountId);
        return AccountResponse.from(user, roles);
    }

    private Set<String> normalizeAndValidateRoles(Set<String> rawRoles) {
        Set<String> result = new HashSet<>();
        for (String raw : rawRoles) {
            result.add(normalizeRole(raw));
        }
        return result;
    }

    private String normalizeRole(String rawRoleCode) {
        if (rawRoleCode == null || rawRoleCode.isBlank()) {
            throw new BusinessException(INVALID_ARGUMENT, "角色不能为空");
        }
        String normalized = rawRoleCode.trim();
        if (!VALID_ROLES.contains(normalized)) {
            throw new BusinessException(INVALID_ARGUMENT, "不支持的角色: " + rawRoleCode);
        }
        return normalized;
    }

    private String normalizeAction(String rawAction) {
        if (rawAction == null || rawAction.isBlank()) {
            throw new BusinessException(INVALID_ARGUMENT, "变更动作不能为空");
        }
        String normalized = rawAction.trim();
        if (!VALID_ACTIONS.contains(normalized)) {
            throw new BusinessException(INVALID_ARGUMENT, "不支持的变更动作: " + rawAction);
        }
        return normalized;
    }

    /** 校验 ACC-04 角色互斥（STUDENT 与 TEACHER/ADMIN 互斥）及角色与学生/教师档案绑定的一致性。 */
    private void validateRoleCombinationAndProfile(Set<String> roles, Long studentId, Long teacherId) {
        boolean hasStudent = roles.contains("STUDENT");
        boolean hasTeacher = roles.contains("TEACHER");
        boolean hasAdmin = roles.contains("ADMIN");

        if (hasStudent && (hasTeacher || hasAdmin)) {
            throw new BusinessException(ErrorCode.ROLE_ASSIGNMENT_CONFLICT, "学生角色不能与教师或管理员角色同时授予");
        }
        if (hasStudent && (studentId == null || teacherId != null)) {
            throw new BusinessException(ErrorCode.ROLE_ASSIGNMENT_CONFLICT, "授予学生角色必须绑定学生档案且不能绑定教师档案");
        }
        if (hasTeacher && (teacherId == null || studentId != null)) {
            throw new BusinessException(ErrorCode.ROLE_ASSIGNMENT_CONFLICT, "授予教师角色必须绑定教师档案且不能绑定学生档案");
        }
        if ((hasTeacher || hasAdmin) && studentId != null) {
            throw new BusinessException(ErrorCode.ROLE_ASSIGNMENT_CONFLICT, "绑定学生档案的账号不能授予教师或管理员角色");
        }
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}

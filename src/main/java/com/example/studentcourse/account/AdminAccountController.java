package com.example.studentcourse.account;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("mysql")
@RestController
@RequestMapping("/api/v1/admin/accounts")
@RequiredArgsConstructor
public class AdminAccountController {

    private final AdminAccountService adminAccountService;

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request,
            @AuthenticationPrincipal LoginIdentity identity) {
        AccountResponse created = adminAccountService.createAccount(request, identity.userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{accountId}/roles")
    public ResponseEntity<AccountResponse> changeRole(
            @PathVariable("accountId") Long accountId,
            @Valid @RequestBody ChangeRoleRequest request,
            @AuthenticationPrincipal LoginIdentity identity) {
        // 操作人必须取自服务端已认证会话，不能由请求体伪造。
        AccountResponse updated = adminAccountService.changeRole(
                accountId,
                request.getRoleCode(),
                request.getAction(),
                request.getReason(),
                identity.userId()
        );
        return ResponseEntity.ok(updated);
    }

    @PatchMapping("/{accountId}/status")
    public ResponseEntity<AccountResponse> updateAccountStatus(
            @PathVariable("accountId") Long accountId,
            @Valid @RequestBody UpdateAccountStatusRequest request,
            @AuthenticationPrincipal LoginIdentity identity) {
        AccountResponse updated = adminAccountService.updateAccountStatus(
                accountId,
                request.getAccountStatus(),
                identity.userId()
        );
        return ResponseEntity.ok(updated);
    }
}

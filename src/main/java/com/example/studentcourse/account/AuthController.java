package com.example.studentcourse.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@Profile("mysql")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequiredArgsConstructor
public class AuthController {

    private final LoginService loginService;
    private final SecurityContextRepository contextRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    @GetMapping("/csrf")
    public ResponseEntity<CsrfToken> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token);
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(
            @Valid @RequestBody LoginRequest input,
            HttpServletRequest request,
            HttpServletResponse response) {
        LoginIdentity identity = loginService.authenticate(input.getUsername(), input.getPassword());

        // 登录时更换会话 ID，并让登录前的 CSRF 令牌失效。
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        csrfTokenRepository.saveToken(null, request, response);

        saveSessionIdentity(identity, request, response);
        return buildIdentityResponse(identity);
    }

    @PostMapping("/switch-role")
    public ResponseEntity<Map<String, Object>> switchRole(
            @AuthenticationPrincipal LoginIdentity currentIdentity,
            @Valid @RequestBody SwitchRoleRequest input,
            HttpServletRequest request,
            HttpServletResponse response) {
        LoginIdentity updated = loginService.switchRole(currentIdentity, input.getActiveRole());
        // 将新的 activeRole 写回服务端会话，后续请求才会生效。
        saveSessionIdentity(updated, request, response);
        return buildIdentityResponse(updated);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        csrfTokenRepository.saveToken(null, request, response);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private void saveSessionIdentity(
            LoginIdentity identity,
            HttpServletRequest request,
            HttpServletResponse response) {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(identity, null, List.of());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        // 保存认证信息，供后续请求从同一会话恢复身份。
        contextRepository.saveContext(context, request, response);
    }

    private ResponseEntity<Map<String, Object>> buildIdentityResponse(LoginIdentity identity) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
                "data", Map.of(
                        "principal", Map.of("userId", identity.userId()),
                        "roles", identity.roles(),
                        "activeRole", identity.activeRole())));
    }
}

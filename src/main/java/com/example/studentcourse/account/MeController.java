package com.example.studentcourse.account;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Profile("mysql")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequiredArgsConstructor
public class MeController {

    private final LoginService loginService;

    @GetMapping
    public ResponseEntity<CurrentUserResponse> me(@AuthenticationPrincipal LoginIdentity identity) {
        CurrentUserResponse response = loginService.getCurrentUser(identity);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}

package com.example.studentcourse.security;

import com.example.studentcourse.account.AppUserMapper;
import com.example.studentcourse.account.LoginIdentity;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 在授权检查前复核已认证会话对应的账号是否仍处于启用状态。
 * 账号停用或删除后清空上下文并销毁旧会话，使全系统所有受保护路由统一返回 401。
 */
public class ActiveAccountFilter extends OncePerRequestFilter {

    private final ObjectProvider<AppUserMapper> appUserMapperProvider;

    public ActiveAccountFilter(ObjectProvider<AppUserMapper> appUserMapperProvider) {
        this.appUserMapperProvider = appUserMapperProvider;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof LoginIdentity identity) {
            AppUserMapper appUserMapper = appUserMapperProvider.getIfAvailable();
            if (appUserMapper != null) {
                Integer status = appUserMapper.selectAccountStatusById(identity.userId());
                if (!Integer.valueOf(1).equals(status)) {
                    SecurityContextHolder.clearContext();
                    HttpSession session = request.getSession(false);
                    if (session != null) {
                        session.invalidate();
                    }
                }
            }
        }
        filterChain.doFilter(request, response);
    }
}

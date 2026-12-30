package com.example.studentcourse.security;

import com.example.studentcourse.account.AdminAccessService;
import com.example.studentcourse.account.AppUserMapper;
import com.example.studentcourse.account.LoginIdentity;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class WebSecurityConfig {

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository contextRepository,
            CsrfTokenRepository csrfRepository,
            ObjectProvider<AppUserMapper> appUserMapperProvider,
            ObjectProvider<AdminAccessService> adminAccessProvider,
            ApiSecurityErrorHandler securityErrorHandler) throws Exception {
        return http
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .securityContext(context -> context.securityContextRepository(contextRepository))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository))
                // 放在 AuthorizationFilter 之前，确保停用账号访问任何受保护路由都统一返 401。
                .addFilterBefore(new ActiveAccountFilter(appUserMapperProvider), AuthorizationFilter.class)
                // 过滤器层 401/403 不经过 @RestControllerAdvice，须单独绑定统一 JSON 错误处理器。
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/health", "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/switch-role", "/api/v1/auth/logout").authenticated()
                        // 只有当前角色和数据库授权同时满足条件，才允许访问管理接口。
                        .requestMatchers("/api/v1/admin/**").access((authentication, context) -> {
                            var user = authentication.get();
                            var adminAccess = adminAccessProvider.getIfAvailable();
                            boolean allowed = user != null
                                    && user.isAuthenticated()
                                    && user.getPrincipal() instanceof LoginIdentity identity
                                    && adminAccess != null
                                    && adminAccess.canAccessAdmin(identity);
                            return new AuthorizationDecision(allowed);
                        })
                        .anyRequest().denyAll())
                .build();
    }
}

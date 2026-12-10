/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.asialjim.web4j.security;

import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.mvc.credential.Web4jSessionContext;
import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.session.SessionToken;
import com.asialjim.web4j.session.Web4jSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;

/**
 * 从请求里提取会话令牌，交给 {@link AuthenticationManager} 完成认证。
 *
 * <h2>为什么走 {@code AuthenticationManager} 而不是直接调 {@code Web4jAuthenticator}</h2>
 *
 * <p>直接调 authenticator 再 {@code SecurityContextHolder.setAuthentication(...)}，
 * 效果上没问题，但绕过了 Spring Security 的认证抽象，代价是：
 * <ul>
 *   <li>无法与其它认证方式并存——想加用户名密码登录就得再写一个 Filter 手动排优先级</li>
 *   <li>{@code AuthenticationManager} 缺席，导致
 *       {@code UserDetailsServiceAutoConfiguration} 触发，启动日志里多一个用不上的内存用户</li>
 * </ul>
 *
 * <p>走 {@code AuthenticationManager} 后，认证逻辑落在
 * {@link Web4jAuthenticationProvider} 里，Filter 只负责"取凭证 + 发起认证 + 写上下文"。
 *
 * <h2>认证失败为什么不中断请求</h2>
 *
 * <p>用户可能只是没登录，或者会话过期——这不是错误，是正常状态。失败信息写进
 * {@link FilterFailureAttributes#FAILURE}，交给授权环节判断：公开接口放行，
 * 受保护接口由 {@code AuthenticationEntryPoint} 返回 401。
 */
@Slf4j
public class Web4jAuthenticationFilter extends OncePerRequestFilter {

    /**
     * 不需要校验 CSRF 的方法。
     *
     * <p>与 {@code Web4jShiroFilter} 保持同一套判断，两个适配模块的行为必须一致——
     * 同一个应用同时接两套框架时，不该出现"这边校验那边不校验"。
     */
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final AuthenticationManager authenticationManager;
    private final Web4jCredentialExtractor extractor;

    public Web4jAuthenticationFilter(AuthenticationManager authenticationManager,
                                     Web4jCredentialExtractor extractor) {
        this.authenticationManager = Objects.requireNonNull(authenticationManager, "authenticationManager 不能为空");
        this.extractor = Objects.requireNonNull(extractor, "extractor 不能为空");
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        if (Objects.isNull(SecurityContextHolder.getContext().getAuthentication()))
            authenticate(request);

        chain.doFilter(request, response);
    }

    private void authenticate(HttpServletRequest request) {

        SessionToken credentials = this.extractor.extract(request);

        // 提取器的契约是"把能拿到的都拿出来"，实际实现永远返回对象、token 可能为 null。
        // 只判对象非空等于没判——会走到 authenticate 抛 ILLEGAL_TOKEN，
        // 而"没带凭证"应该报 LOGIN_REQUIRED
        if (Objects.isNull(credentials) || !StringUtils.hasText(credentials.token())) {
            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-跳过 未取到凭证 path={}", request.getRequestURI());
            return;
        }

        boolean verifyCsrf = !SAFE_METHODS.contains(request.getMethod().toUpperCase());

        try {
            Authentication authentication = this.authenticationManager.authenticate(
                    Web4jAuthenticationToken.unauthenticated(credentials, verifyCsrf));

            SecurityContextHolder.getContext().setAuthentication(authentication);

            // 同时放进请求作用域：业务代码用 Web4jSessionContext.require(request)
            // 取会话，不该因为底层换了安全框架就改写法。三条认证路径都往这里放
            Web4jSession session = ((Web4jAuthenticationToken) authentication).getSession();
            Web4jSessionContext.set(request, session);

            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-成功 userid={} path={}", session.getUserid(), request.getRequestURI());

        } catch (Throwable e) {

            /*
             * 认证失败不是错误——用户可能只是没登录，或者登录已过期。
             * 交给授权环节决定是放行（公开接口）还是拒绝（受保护接口）。
             *
             * 关键：只把"有业务含义的原始异常"写进 FILURE。
             *
             * AuthenticationException 是 Spring Security 的包装类型，没有对应的
             * ThrowableMapper，写进去会被兜底成 500。但它的 cause 是
             * Web4jAuthenticator 抛的 BusinessException——那个带着 ResCode
             * （如 CSRF 失败是 403、令牌无效是 401），必须保留。
             *
             * 没有 cause 时（如 Provider 直接抛的 BadCredentialsException）
             * 什么都不写，让 AuthenticationEntryPoint 用 LOGIN_REQUIRED 兜底成 401。
             */
            Throwable cause = e.getCause();
            Throwable failure = Objects.nonNull(cause) ? cause : null;
            if (failure != null)
                request.setAttribute(FilterFailureAttributes.FAILURE, failure);

            SecurityContextHolder.clearContext();

            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-失败 type={} path={}",
                        e.getClass().getSimpleName(), request.getRequestURI());
        }
    }
}

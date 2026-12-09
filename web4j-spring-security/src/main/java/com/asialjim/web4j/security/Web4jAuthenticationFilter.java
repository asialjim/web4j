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
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;

/**
 * 把 web4j 的会话认证结果写进 Spring Security 的上下文。
 *
 * <p>这个 Filter <b>不决定</b>请求能不能过。它只做一件事：能认证就填
 * {@code SecurityContext}，不能认证就清空——之后由 Spring Security 的授权环节
 * 按使用方配置的规则决定放行、401 还是 403。
 *
 * <p>这一点很关键。如果这里认证失败就返回 401，那么公开接口（登录页、健康检查、
 * 静态资源）也会被拦住，使用方只能在 {@code permitAll()} 和"放行但没身份"之间二选一，
 * 没法表达"可选登录"这种需求。
 *
 * <p>已经存在 {@code Authentication} 时不重复认证——Spring Security 的链上可能有
 * 别的机制（比如记住我、测试用的 {@code @WithMockUser}）先写入了上下文。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jAuthenticationFilter extends OncePerRequestFilter {

    /**
     * 不校验 CSRF 的方法。
     *
     * <p>这几个方法按 HTTP 语义不应改变服务端状态，CSRF 防护对它们没有意义，
     * 而且浏览器发起的 {@code GET} 也不会带自定义头。
     */
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final Web4jAuthenticator authenticator;
    private final Web4jCredentialExtractor extractor;

    /**
     * @param authenticator 会话认证器
     * @param extractor     凭证提取器
     */
    public Web4jAuthenticationFilter(Web4jAuthenticator authenticator,
                                     Web4jCredentialExtractor extractor) {
        this.authenticator = Objects.requireNonNull(authenticator, "authenticator 不能为空");
        this.extractor = Objects.requireNonNull(extractor, "extractor 不能为空");
    }

    @Override
    protected void doFilterInternal(@SuppressWarnings("NullableProblems") HttpServletRequest request,
                                    @SuppressWarnings("NullableProblems") HttpServletResponse response,
                                    @SuppressWarnings("NullableProblems") FilterChain chain) throws ServletException, IOException {

        if (Objects.isNull(SecurityContextHolder.getContext().getAuthentication()))
            authenticate(request);

        chain.doFilter(request, response);
    }

    /**
     * 尝试认证；失败只清空上下文，不中断请求。
     *
     * @param request 请求
     */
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

        try {
            Web4jSession session = this.authenticator.authenticate(credentials, !SAFE_METHODS.contains(request.getMethod().toUpperCase()));

            SecurityContextHolder.getContext().setAuthentication(Web4jAuthenticationToken.authenticated(session));

            // 同时放进请求作用域：业务代码用 Web4jSessionContext.require(request)
            // 取会话，不该因为底层换了安全框架就改写法。三条认证路径都往这里放
            Web4jSessionContext.set(request, session);

            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-成功 userid={} path={}", session.getUserid(), request.getRequestURI());
        } catch (Throwable e) {
            request.setAttribute(FilterFailureAttributes.FAILURE,e);
            // 认证失败不是错误——用户可能只是没登录，或者登录已过期。
            // 交给授权环节决定是放行（公开接口）还是拒绝（受保护接口）。
            SecurityContextHolder.clearContext();
            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-失败 path={}",  request.getRequestURI());
        }
    }
}

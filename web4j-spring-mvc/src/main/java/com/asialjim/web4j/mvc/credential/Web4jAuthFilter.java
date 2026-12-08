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
package com.asialjim.web4j.mvc.credential;

import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.mvc.filter.FilterFailureDispatcher;
import com.asialjim.web4j.session.SessionErrorCode;
import com.asialjim.web4j.session.SessionToken;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.PathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * 不依赖安全框架时的基础认证过滤器。
 *
 * <p>引了 Spring Security 或 Shiro 就<b>不要</b>用这个——那两套有自己的过滤链，
 * 再叠一层会重复认证。
 *
 * <h2>职责</h2>
 *
 * <ol>
 *   <li><b>尝试认证</b>：请求带凭证就调 {@link Web4jAuthenticator}，成功则把会话
 *       放进 {@link Web4jSessionContext}。失败只记 attribute，不立即拒绝——
 *       公开接口带着一个过期凭证应该照常访问</li>
 *   <li><b>路径判定</b>：命中 {@code permit-all} 放行、命中 {@code authenticated}
 *       要求会话；都没命中看 {@code defaultAuthenticated}</li>
 *   <li><b>失败转交</b>：需要会话却没有时，把原因交给
 *       {@link FilterFailureDispatcher}，由它转发给 {@code FilterFailureController}
 *       再抛给 {@code ExceptionAdvice}——响应的格式、字符集、内部调用协议全部复用
 *       那一套，这里不写任何序列化代码</li>
 * </ol>
 *
 * <h2>为什么是 Filter 而不是 HandlerInterceptor</h2>
 *
 * <p>拦截器能拿到 {@code HandlerMethod}、能读方法级注解，这是它的优势；代价是它跑在
 * {@code DispatcherServlet} 内部，对静态资源、未匹配路径、异步请求的覆盖面不如 Filter。
 * 这里选 Filter，路径规则只能走配置——用注解声明权限请引安全框架。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jAuthFilter extends OncePerRequestFilter {

    /**
     * 不校验 CSRF 的方法。
     */
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final Web4jAuthenticator authenticator;
    private final Web4jCredentialExtractor extractor;
    private final Set<String> permitAll;
    private final Set<String> authenticated;
    private final boolean defaultAuthenticated;
    private final PathMatcher pathMatcher = new AntPathMatcher();

    /**
     * @param authenticator        会话认证器
     * @param extractor            凭证提取器
     * @param permitAll            放行的路径模式
     * @param authenticated        需要登录的路径模式
     * @param defaultAuthenticated 未匹配上面两组时是否需要登录
     */
    public Web4jAuthFilter(Web4jAuthenticator authenticator,
                           Web4jCredentialExtractor extractor,
                           Set<String> permitAll,
                           Set<String> authenticated,
                           boolean defaultAuthenticated) {
        this.authenticator = Objects.requireNonNull(authenticator, "authenticator 不能为空");
        this.extractor = Objects.requireNonNull(extractor, "extractor 不能为空");
        this.permitAll = permitAll == null ? Collections.emptySet() : Set.copyOf(permitAll);
        this.authenticated = authenticated == null ? Collections.emptySet() : Set.copyOf(authenticated);
        this.defaultAuthenticated = defaultAuthenticated;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {

        authenticateIfPresent(request);

        if (!requiresSession(request)) {
            chain.doFilter(request, response);
            return;
        }

        if (Objects.nonNull(Web4jSessionContext.get(request))) {
            chain.doFilter(request, response);
            return;
        }

        // 认证阶段可能已经失败过，那个异常带着更具体的业务码（ILLEGAL_TOKEN / ILLEGAL_CSRF）
        Throwable failure = resolveFailure(request);
        FilterFailureDispatcher.dispatch(request, response, failure);
    }

    /**
     * 有凭证就认证，失败只记 attribute。
     *
     * @param request 请求
     */
    private void authenticateIfPresent(HttpServletRequest request) {
        SessionToken credentials = this.extractor.extract(request);
        if (Objects.isNull(credentials))
            return;

        try {
            boolean verifyCsrf = !SAFE_METHODS.contains(request.getMethod().toUpperCase());
            Web4jSession session = this.authenticator.authenticate(credentials, verifyCsrf);
            Web4jSessionContext.set(request, session);

            if (log.isDebugEnabled())
                log.debug("[web4j-auth]-认证-成功 userid={} path={}",
                        session.getUserid(), request.getRequestURI());
        } catch (Exception e) {
            // 不在这里拒绝：公开接口带着坏凭证应该照常访问
            request.setAttribute(FilterFailureAttributes.FAILURE, e);

            if (log.isDebugEnabled())
                log.debug("[web4j-auth]-认证-失败 type={} path={}",
                        e.getClass().getSimpleName(), request.getRequestURI());
        }
    }

    /**
     * 路径是否需要会话。
     *
     * @param request 请求
     * @return 是否需要
     */
    private boolean requiresSession(HttpServletRequest request) {
        String path = request.getRequestURI();

        for (String pattern : this.permitAll) {
            if (this.pathMatcher.match(pattern, path))
                return false;
        }

        for (String pattern : this.authenticated) {
            if (this.pathMatcher.match(pattern, path))
                return true;
        }

        return this.defaultAuthenticated;
    }

    /**
     * 取出认证阶段记下的失败；没有就给一个通用的"需要登录"。
     *
     * @param request 请求
     * @return 失败原因
     */
    private Throwable resolveFailure(HttpServletRequest request) {
        Object attribute = request.getAttribute(FilterFailureAttributes.FAILURE);
        if (attribute instanceof Throwable throwable)
            return throwable;
        return SessionErrorCode.LOGIN_REQUIRED.ex();
    }
}

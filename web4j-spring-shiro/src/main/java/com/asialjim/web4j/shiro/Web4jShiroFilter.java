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
package com.asialjim.web4j.shiro;

import com.asialjim.web4j.exception.ExceptionMappingResolver;
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.mvc.credential.Web4jSessionContext;
import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.mvc.filter.FilterFailureDispatcher;
import com.asialjim.web4j.session.SessionErrorCode;
import com.asialjim.web4j.session.SessionToken;
import com.asialjim.web4j.session.Web4jSession;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.web.filter.authc.AuthenticatingFilter;

import java.util.Objects;
import java.util.Set;

/**
 * 用 web4j 的凭证做 Shiro 认证的过滤器。
 *
 * <p>继承 {@link AuthenticatingFilter} 而不是自己写 {@code OncePerRequestFilter}：
 * Shiro 的 {@code AbstractShiroFilter} 已经在链上，只有走它的过滤器体系才能拿到
 * 已经绑定到当前线程的 {@code Subject}。在它外面另起一个 Servlet Filter 拿不到，
 * 也会打乱 Shiro 的请求生命周期。
 *
 * <p>使用方把它注册进 {@code ShiroFilterFactoryBean}：
 * <pre>{@code
 * ShiroFilterFactoryBean bean = new ShiroFilterFactoryBean();
 * bean.setSecurityManager(securityManager);
 * bean.setFilters(Map.of("web4j", web4jShiroFilter));
 * bean.setFilterChainDefinitionMap(Map.of(
 *         "/api/public/**", "anon",
 *         "/api/**", "web4j"
 * ));
 * }</pre>
 *
 * <p>认证失败时走 {@link AuthenticatingFilter} 的默认行为（401），不在这里写响应体。
 * 原因是 Shiro 的过滤器跑在 Spring MVC 之前，{@code ResponseBodyAdvice} 碰不到它——
 * 想返回 {@code Result} 结构只能手写序列化，那等于在这个模块里重新实现一遍
 * {@code ExceptionAdvice}。使用方需要统一格式时覆盖 {@code onAccessDenied} 即可。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jShiroFilter extends AuthenticatingFilter {

    /**
     * 过滤器在 Shiro 链里的固定名称。
     *
     * <p>固定而不开放配置——它在 {@code filter-chain} 里被引用，名字由使用方随便改
     * 只会让"复制别人文档里的 {@code web4j: anon} 却不生效"这种事发生。
     */
    public static final String NAME = "web4j";

    /**
     * 不校验 CSRF 的方法。
     *
     * <p>与 {@code Web4jAuthenticationFilter} 保持同一套判断，两个适配模块的行为
     * 必须一致——同一个应用同时接两套框架时，不该出现"这边校验那边不校验"。
     */
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final Web4jCredentialExtractor extractor;

    /**
     * @param extractor 凭证提取器
     */
    public Web4jShiroFilter(Web4jCredentialExtractor extractor) {
        this.extractor = Objects.requireNonNull(extractor, "extractor 不能为空");
    }

    /**
     * 把请求变成 Shiro 令牌。
     *
     * <p>返回 {@code null} 表示"这个请求没带凭证"，Shiro 会当作认证失败处理，
     * 不会走进 Realm。
     *
     * @param request  请求
     * @param response 响应
     * @return Shiro 令牌；无凭证时为 {@code null}
     */
    @Override
    protected AuthenticationToken createToken(ServletRequest request, ServletResponse response) {
        SessionToken credentials = this.extractor.extract((HttpServletRequest) request);
        if (Objects.isNull(credentials)) {
            if (log.isDebugEnabled())
                log.debug("[web4j-shiro]-认证-跳过 未取到凭证");
            return null;
        }

        boolean verifyCsrf = !SAFE_METHODS.contains(((HttpServletRequest) request).getMethod().toUpperCase());
        return new Web4jShiroToken(credentials, verifyCsrf);
    }

    /**
     * 判断是否放行。
     *
     * <p>已认证直接放行；未认证则尝试用请求里的凭证登录。登录失败返回 {@code false}，
     * 交给 {@code onAccessDenied} 处理。
     *
     * @param request     请求
     * @param response    响应
     * @param mappedValue 链上配置的值
     * @return 是否放行
     */
    @Override
    protected boolean isAccessAllowed(ServletRequest request,
                                      ServletResponse response,
                                      Object mappedValue) {

        Subject subject = getSubject(request, response);

        // 已经认证过（同一次请求里 Shiro 复用了 Subject）也要把会话放进请求作用域，
        // 否则业务代码 Web4jSessionContext.require(request) 拿不到
        if (subject.isAuthenticated()) {
            publishSession(request, subject);
            return true;
        }

        try {
            boolean allowed = executeLogin(request, response);

            if (allowed)
                publishSession(request, getSubject(request, response));

            return allowed;
        } catch (Throwable e) {
            // executeLogin 声明了 Exception，凭证提取阶段的意外错误也在这里兜住
            log.warn("[web4j-shiro]-认证-异常 message={}", e.getMessage());
            request.setAttribute(FilterFailureAttributes.FAILURE, e);
            return false;
        }
    }


    /**
     * 把 Shiro 的 principal 放进请求作用域。
     *
     * <p>{@link Web4jShiroRealm} 把 {@code Web4jSession} 作为 principal 返回，
     * 业务侧统一通过 {@code Web4jSessionContext} 取——不该因为底层用 Shiro
     * 还是 Spring Security 而改写法。
     *
     * @param request 请求
     * @param subject Shiro 主体
     */
    private static void publishSession(ServletRequest request, Subject subject) {
        if (!(request instanceof HttpServletRequest httpRequest))
            return;

        Object principal = subject.getPrincipal();
        if (principal instanceof Web4jSession session)
            Web4jSessionContext.set(httpRequest, session);
    }

    /**
     * 认证不通过时的响应。
     *
     * <p>与 Spring Security 侧走同一套：从 {@link FilterFailureAttributes#FAILURE}
     * 取出原始异常，交给 {@link ExceptionMappingResolver} 映射成统一的 {@code Result}，
     * 再写出状态码与响应体。两边格式完全一致。
     *
     * <p>读不到 attribute 时（理论上不该发生——{@link #isAccessAllowed} 一定会写）
     * 退回 {@link ExceptionMappingResolver} 的兜底映射，而不是在这里另造一个状态码。
     *
     * <p>不用父类的默认实现（{@code saveRequestAndRedirectToLogin}）：纯 API 场景
     * 没有登录页可跳，重定向会让客户端收到一个 302 而不是明确的 401。
     *
     * @param request  请求
     * @param response 响应
     * @return 永远 {@code false}，中断链
     */
    @Override
    protected boolean onAccessDenied(ServletRequest request, ServletResponse response) {
        Object attribute = request.getAttribute(FilterFailureAttributes.FAILURE);
        // 没有原始异常时不能抛 Shiro 的 AuthenticationException——它没有对应的
        // ThrowableMapper，会被兜底成 500。用户只是没登录，应该是 401
        Throwable failure = attribute instanceof Throwable throwable
                ? throwable
                : SessionErrorCode.LOGIN_REQUIRED.ex();

        if (log.isDebugEnabled())
            log.debug("[web4j-shiro]-认证-拒绝 path={} type={}",
                    ((HttpServletRequest) request).getRequestURI(),
                    failure.getClass().getSimpleName());

        // 转交给 MVC 的异常处理链，与 Spring Security 侧、ExceptionAdvice 共用同一套包装逻辑
        if (!FilterFailureDispatcher.dispatch(request, response, failure))
            ((HttpServletResponse) response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);

        return false;
    }
}

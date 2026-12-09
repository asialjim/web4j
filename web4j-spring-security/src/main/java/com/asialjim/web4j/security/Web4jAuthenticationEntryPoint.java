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

import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.mvc.filter.FilterFailureDispatcher;
import com.asialjim.web4j.session.SessionErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 未认证时把失败转交给 MVC 的异常处理链。
 *
 * <p><b>不在这里写响应。</b>直接在 Filter 层序列化意味着要自己决定 JSON 还是 XML、
 * 字符集是什么、要不要按内部调用协议包装——那是 {@code ExceptionAdvice} 的职责，
 * 在 Filter 层重写一遍就会有第二份会漂移的逻辑。
 *
 * <p>做法是把原始异常存进 attribute，转发到 {@code FilterFailureController}，
 * 由它重新抛出，最终落到 {@code ExceptionAdvice}。
 *
 * <p>优先用 {@link FilterFailureAttributes#FAILURE} 里的异常而不是框架给的
 * {@link AuthenticationException}：后者会把 {@code LOGIN_REQUIRED}、
 * {@code ILLEGAL_TOKEN}、{@code ILLEGAL_CSRF} 压成同一个 401，客户端分不清
 * "没登录"和"凭证非法"。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(@NonNull HttpServletRequest request,
                         @NonNull HttpServletResponse response,
                         @NonNull AuthenticationException authException) {

        Throwable failure = resolveFailure(request, authException);

        if (log.isDebugEnabled())
            log.debug("[web4j-security]-未认证-转交异常处理 type={} path={}",
                    failure.getClass().getSimpleName(), request.getRequestURI());

        if (!FilterFailureDispatcher.dispatch(request, response, failure))
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    /**
     * 找出真正的失败原因。
     *
     * @param request       请求
     * @param authException 框架给的异常
     * @return 优先返回 attribute 里的原始异常
     */
    private Throwable resolveFailure(HttpServletRequest request, AuthenticationException authException) {
        Object attribute = request.getAttribute(FilterFailureAttributes.FAILURE);
        if (attribute instanceof Throwable throwable)
            return throwable;

        // 没有原始异常时不能直接抛框架的 AuthenticationException——
        // 它没有对应的 ThrowableMapper，会被兜底成 500。用户只是没登录，应该是 401
        return SessionErrorCode.LOGIN_REQUIRED.ex();
    }
}

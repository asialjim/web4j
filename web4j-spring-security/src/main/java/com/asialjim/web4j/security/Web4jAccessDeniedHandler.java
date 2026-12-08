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
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 无权限时把失败转交给 MVC 的异常处理链。
 *
 * <p>与 {@link Web4jAuthenticationEntryPoint} 走同一条路：不在 Filter 层写响应。
 *
 * <p>与认证失败的区别在于原因来源——这里没有 attribute 可读，异常是
 * Spring Security 的 {@link AccessDeniedException}。它不携带业务码，交给
 * {@code ExceptionMappingResolver} 会被 {@code RuntimeExceptionMapper} 映射成 500。
 * 所以先转成带 403 业务码的异常，再转交，让 {@code ExceptionAdvice} 拿到正确的状态码。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jAccessDeniedHandler implements AccessDeniedHandler {

    @Override
    public void handle(@NonNull HttpServletRequest request,
                       @NonNull HttpServletResponse response,
                       @NonNull AccessDeniedException accessDeniedException) {

        if (log.isDebugEnabled())
            log.debug("[web4j-security]-无权限-转交异常处理 path={} message={}",
                    request.getRequestURI(), accessDeniedException.getMessage());

        Throwable throwable = resolveFailure(request, accessDeniedException);

        // 换成带 ResCode 的异常，让 ExceptionAdvice 映射出 403 而不是 500
        if (!FilterFailureDispatcher.dispatch(request, response, throwable))
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    }


    /**
     * 找出真正的失败原因。
     *
     * @param request       请求
     * @param accessDeniedException 框架给的异常
     * @return 优先返回 attribute 里的原始异常
     */
    private Throwable resolveFailure(HttpServletRequest request, AccessDeniedException accessDeniedException) {
        Object attribute = request.getAttribute(FilterFailureAttributes.FAILURE);
        if (attribute instanceof Throwable throwable)
            return throwable;
        return accessDeniedException;
    }
}

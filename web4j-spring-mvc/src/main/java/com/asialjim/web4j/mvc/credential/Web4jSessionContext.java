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

import com.asialjim.web4j.session.SessionErrorCode;
import com.asialjim.web4j.session.Web4jSession;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Objects;

/**
 * 当前请求的会话。
 *
 * <p>由认证过滤器在请求进入时写入，业务代码从这里取。
 *
 * <p><b>为什么放 request attribute 而不是 ThreadLocal</b>：request 天然跟着请求走，
 * 请求结束自动失效；ThreadLocal 要靠 {@code finally} 清理，漏一次就污染后续请求
 * （线程池复用）。代价是跨线程（比如 {@code @Async}）取不到——Web 场景基本同步，
 * 这个限制可以接受。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class Web4jSessionContext {

    /**
     * 请求属性名。
     */
    private static final String ATTRIBUTE = "com.asialjim.web4j.mvc.session";

    private Web4jSessionContext() {
    }

    /**
     * 写入会话。
     *
     * @param request 请求
     * @param session 会话
     */
    public static void set(HttpServletRequest request, Web4jSession session) {
        if (Objects.isNull(request))
            return;
        request.setAttribute(ATTRIBUTE, session);
    }

    /**
     * 取会话。
     *
     * @param request 请求
     * @return 会话；未认证时为 {@code null}
     */
    public static Web4jSession get(HttpServletRequest request) {
        if (Objects.isNull(request))
            return null;

        Object value = request.getAttribute(ATTRIBUTE);
        return value instanceof Web4jSession session ? session : null;
    }

    public static Web4jSession get() {
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (!(requestAttributes instanceof ServletRequestAttributes attributes))
            return null;

        HttpServletRequest request = attributes.getRequest();
        return get(request);
   }

    /**
     * 取会话，没有就抛 {@link SessionErrorCode#LOGIN_REQUIRED}。
     *
     * <p>抛的是 {@code BusinessException}，会被 {@code ExceptionAdvice} 映射成
     * 401 + 统一响应体——业务代码不需要自己拼错误响应。
     *
     * @param request 请求
     * @return 会话，非 {@code null}
     */
    public static Web4jSession require(HttpServletRequest request) {
        Web4jSession session = get(request);
        if (Objects.isNull(session))
            throw SessionErrorCode.LOGIN_REQUIRED.ex();
        return session;
    }

    /**
     * 清除会话。
     *
     * @param request 请求
     */
    public static void clear(HttpServletRequest request) {
        if (Objects.nonNull(request))
            request.removeAttribute(ATTRIBUTE);
    }
}

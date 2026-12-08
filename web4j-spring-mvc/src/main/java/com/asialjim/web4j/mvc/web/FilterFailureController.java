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
package com.asialjim.web4j.mvc.web;

import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.mvc.support.RequestPaths;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Filter 失败的转发落点。
 *
 * <p>它只做一件事：把 Filter 阶段存进 attribute 的异常<b>重新抛出来</b>，
 * 让 {@code DispatcherServlet} 的异常解析链接管——之后的响应包装、内部调用协议、
 * 内容协商全部由 {@code ExceptionAdvice} 与 {@code HttpMessageConverter} 负责。
 *
 * <p>方法声明为 {@code void} 且永远抛异常：正常路径不返回，所以
 * {@code ResponseBodyAdvice} 的包装分支不会被触发。
 *
 * <p><b>不要给它加 {@code @IgnoreWrapResult}</b>——异常响应的形状由
 * {@code ExceptionAdvice} 决定，不经过包装 advice 的判断。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@RestController
public class FilterFailureController {

    /**
     * 取出失败原因并抛出。
     *
     * @param request 请求
     */
    @RequestMapping(FilterFailureAttributes.FORWARD_PATH)
    public void handle(HttpServletRequest request) {
        Object failure = request.getAttribute(FilterFailureAttributes.FAILURE);

        if (log.isDebugEnabled())
            log.debug("[web4j-filter]-转发-落点 originalPath={} type={}",
                    // 原始路径而不是转发落点，否则日志里看不出客户端请求的是哪儿
                    RequestPaths.pathOf(request),
                    failure == null ? "null" : failure.getClass().getSimpleName());

        if (failure instanceof RuntimeException runtime)
            throw runtime;

        if (failure instanceof Error error)
            throw error;

        // 走了转发却没留下原因，说明是调用方（Filter）漏写了 attribute。
        // 抛一个明确的异常，让日志能定位到根因，而不是返回一个空响应。
        log.warn("[web4j-filter]-转发-未记录失败原因 originalPath={}", RequestPaths.pathOf(request));
        throw new IllegalStateException("Filter 失败，但未记录失败原因");
    }
}

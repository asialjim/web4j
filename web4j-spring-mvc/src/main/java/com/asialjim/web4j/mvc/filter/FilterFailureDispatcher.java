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
package com.asialjim.web4j.mvc.filter;

import com.asialjim.web4j.mvc.support.RequestPaths;
import com.asialjim.web4j.mvc.web.FilterFailureController;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.Objects;

/**
 * 把 Filter 阶段的失败转交给 MVC 的异常处理链。
 *
 * <p>安全框架的 EntryPoint / onAccessDenied 里调一行即可：
 * <pre>{@code
 * FilterFailureDispatcher.dispatch(request, response, businessException);
 * }</pre>
 *
 * <p>之后由 {@link FilterFailureController} 重新抛出，{@code ExceptionAdvice} 统一生成响应——
 * 格式、字符集、内部调用协议都与其他异常完全一致，Filter 层不需要碰序列化。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public final class FilterFailureDispatcher {

    private FilterFailureDispatcher() {
    }

    /**
     * 记录失败原因并转发到异常处理落点。
     *
     * <p>转发失败时只记日志、不抛异常——此时响应已不可控，再抛只会让容器回一个
     * 覆盖真实原因的 500 页面。响应会保持空状态码，客户端至少能看到连接异常。
     *
     * @param request  请求
     * @param response 响应
     * @param failure  原始失败原因
     * @return 转发是否成功
     */
    public static boolean dispatch(ServletRequest request, ServletResponse response, Throwable failure) {
        Objects.requireNonNull(request, "request 不能为空");
        Objects.requireNonNull(failure, "failure 不能为空");

        // 已经在转发处理失败响应的过程中了——再转发一次会无限递归。
        // 典型场景：安全框架的过滤链没有放行 FORWARD_PATH，转发落点又被拦，
        // 又一次进到 EntryPoint / onAccessDenied，栈直接溢出。
        // 这里只判"是不是第一次"（remember 只写一次），各 starter 仍然应该放行该路径。
        if (Objects.nonNull(request.getAttribute(RequestPaths.ATTRIBUTE_ORIGINAL_PATH))) {
            log.warn("[web4j-filter]-转发-跳过 已在转发中，请检查安全框架是否放行 {}",
                    FilterFailureAttributes.FORWARD_PATH);
            return false;
        }

        request.setAttribute(FilterFailureAttributes.FAILURE, failure);

        // 转发前记下客户端真正访问的路径与方法，供 ExceptionAdvice / ResponseAdvice /
        // FilterFailureController 读取——转发之后 getRequestURI() 返回的是落点路径
        if (request instanceof HttpServletRequest http)
            RequestPaths.remember(http);

        try {
            RequestDispatcher dispatcher = request.getRequestDispatcher(FilterFailureAttributes.FORWARD_PATH);
            if (dispatcher == null) {
                log.warn("[web4j-filter]-转发-找不到路径 path={}", FilterFailureAttributes.FORWARD_PATH);
                return false;
            }

            dispatcher.forward(request, response);
            return true;
        } catch (ServletException | IOException e) {
            String path = request instanceof HttpServletRequest http
                    ? http.getRequestURI()
                    : FilterFailureAttributes.FORWARD_PATH;
            log.error("[web4j-filter]-转发-失败 path={} message={}", path, e.getMessage(), e);
            return false;
        }
    }
}

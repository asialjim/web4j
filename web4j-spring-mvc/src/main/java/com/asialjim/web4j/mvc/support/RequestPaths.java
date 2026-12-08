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
package com.asialjim.web4j.mvc.support;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 从请求里取"客户端实际访问的"路径与方法。
 *
 * <h2>为什么不能直接用 getRequestURI()</h2>
 *
 * <p>发生 {@link RequestDispatcher#forward} 之后，{@code getRequestURI()} 返回的是
 * <b>目标路径</b>而不是客户端请求的路径。这对两处是致命的：
 *
 * <ul>
 *   <li><b>内部调用签名验证</b>：客户端签的是原路径，服务端拿目标路径去验必然对不上，
 *       内部调用会被误判成外部调用，响应形状整个错位</li>
 *   <li><b>日志</b>：只看到转发落点，不知道真实请求打的是哪里</li>
 * </ul>
 *
 * <h2>为什么自己记一份</h2>
 *
 * <p>Servlet 规范会设置 {@code jakarta.servlet.forward.request_uri}，理论上读它就够。
 * 但那是<b>容器行为</b>——不同容器、不同转发方式（{@code async} 之后 forward、
 * 某些网关下的嵌套转发）表现未必一致。主动调一次 {@link #remember} 把原始值存下来，
 * 就多了一层不依赖容器的保障。
 *
 * <p>查找顺序：自己记的 → 规范的 forward 属性 → 原始 {@code getRequestURI()}。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class RequestPaths {

    /**
     * 原始路径的 attribute 名。
     */
    public static final String ATTRIBUTE_ORIGINAL_PATH = "com.asialjim.web4j.mvc.original-path";

    /**
     * 原始方法的 attribute 名。
     */
    public static final String ATTRIBUTE_ORIGINAL_METHOD = "com.asialjim.web4j.mvc.original-method";

    private RequestPaths() {
    }

    /**
     * 在转发之前记录原始路径与方法。
     *
     * <p>只在<b>尚未记录</b>时写入：嵌套转发时保留最外层（也就是客户端真实访问）的值，
     * 不会被后续转发覆盖。
     *
     * @param request 请求
     */
    public static void remember(HttpServletRequest request) {
        if (request == null)
            return;

        if (request.getAttribute(ATTRIBUTE_ORIGINAL_PATH) == null)
            request.setAttribute(ATTRIBUTE_ORIGINAL_PATH, pathOf(request));

        if (request.getAttribute(ATTRIBUTE_ORIGINAL_METHOD) == null)
            request.setAttribute(ATTRIBUTE_ORIGINAL_METHOD, methodOf(request));
    }

    /**
     * 取客户端实际请求的路径。
     *
     * @param request 请求
     * @return 原始路径；未发生转发时就是 {@code getRequestURI()}
     */
    public static String pathOf(HttpServletRequest request) {
        if (request == null)
            return "";

        // 1. 自己记的
        Object remembered = request.getAttribute(ATTRIBUTE_ORIGINAL_PATH);
        if (remembered instanceof String path && !path.isEmpty())
            return path;

        // 2. Servlet 规范的 forward 属性
        Object forwarded = request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI);
        if (forwarded instanceof String path && !path.isEmpty())
            return path;

        // 3. 没转发过
        return request.getRequestURI();
    }

    /**
     * 取客户端实际使用的 HTTP 方法。
     *
     * <p>与路径不同，forward 不改变 method，所以正常情况下 {@code getMethod()} 就是对的。
     * 保留 {@link #ATTRIBUTE_ORIGINAL_METHOD} 是为了极端场景——比如容器在异步分派后
     * 重建了请求对象。
     *
     * @param request 请求
     * @return 原始方法
     */
    public static String methodOf(HttpServletRequest request) {
        if (request == null)
            return "";

        Object remembered = request.getAttribute(ATTRIBUTE_ORIGINAL_METHOD);
        if (remembered instanceof String method && !method.isEmpty())
            return method;

        return request.getMethod();
    }
}

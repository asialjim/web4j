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

/**
 * 认证失败在请求生命周期中的传递键与转发路径。
 *
 * <h2>为什么需要转发</h2>
 *
 * <p>安全框架的过滤器跑在 {@code DispatcherServlet} <b>之前</b>。它们在认证失败时
 * 直接写响应——但那样就得自己决定 JSON 还是 XML、字符集是什么、要不要按内部调用
 * 协议包装，等于把 {@code ExceptionAdvice} 的整套逻辑在 Filter 层重写一遍。
 *
 * <p>更糟的是这份逻辑会有<b>三份拷贝</b>：{@code ExceptionAdvice} 一份、
 * Spring Security 的 EntryPoint 一份、Shiro 的 {@code onAccessDenied} 一份。
 * 任何一处改了（比如调整 {@code x-res-msg} 的编码），另外两处就悄悄落后了。
 *
 * <h2>怎么避免</h2>
 *
 * <pre>
 *   Filter 认证失败
 *     → request.setAttribute(FAILURE, 原始异常)
 *     → forward({@link #FORWARD_PATH})
 *         → {@code FilterFailureController} 取出异常、重新抛出
 *             → DispatcherServlet 的异常解析
 *                 → {@code ExceptionAdvice} 统一处理
 *                     → HttpMessageConverter 决定格式与字符集
 * </pre>
 *
 * <p>{@code forward} 默认只走 dispatcher type 为 {@code FORWARD} 的过滤器，
 * 所以不会再次进入认证 Filter，不存在死循环。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface FilterFailureAttributes {

    /**
     * Filter 失败原因的 attribute 名。
     *
     * <p>存的是<b>原始异常</b>：Spring Security 侧直接存 {@code BusinessException}，
     * Shiro 侧从 {@code AuthenticationException.getCause()} 取出来再存。
     * 这样 {@code ExceptionAdvice} 能按原始类型映射出正确的业务码，而不是把
     * {@code LOGIN_REQUIRED} / {@code ILLEGAL_TOKEN} / {@code ILLEGAL_CSRF} 压成同一个 401。
     */
    String FAILURE = "com.asialjim.web4j.mvc.filter.failure";

    /**
     * 认证失败转发的内部路径。
     *
     * <p>带 {@code web4j/internal} 前缀，与业务路径区分开，减少撞车可能。
     * 这个路径不需要使用方注册任何 Controller——{@code FilterFailureController} 由本模块提供。
     */
    String FORWARD_PATH = "/web4j/internal/filter-failure";
}

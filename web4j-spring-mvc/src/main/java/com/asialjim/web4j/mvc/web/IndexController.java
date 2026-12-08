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

import com.asialjim.web4j.annotation.IgnoreWrapResult;
import lombok.AllArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内置探针接口。
 *
 * <p>用来确认 {@code web4j} 装配完成后请求链路是通的：
 * <ul>
 *   <li>{@code /index} 返回「应用名 + Index」，能验证环境属性读取正常</li>
 *   <li>{@code /health} 返回裸 {@code 200}，能验证响应写出正常</li>
 * </ul>
 *
 * <p>两个接口都标了 {@link IgnoreWrapResult}，返回的是裸字符串与裸数字——
 * 探针要能被任何客户端（curl、负载均衡健康检查）直接读懂，包成 {@code Result}
 * 反而增加了解析成本。
 *
 * <p><b>注意</b>：这两个路径会占用 {@code /index} 与 {@code /health}。
 * 使用方如果也要用同名路径，需要在本库里调整或屏蔽。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@RestController
@AllArgsConstructor
public class IndexController {

    /**
     * 应用上下文，用来读 {@code spring.application.name}。
     */
    private final ApplicationContext applicationContext;

    /**
     * 应用名探针。
     *
     * @return 应用名 + Index
     */
    @IgnoreWrapResult
    @GetMapping("/index")
    public String index() {
        return this.applicationContext.getEnvironment().getProperty("spring.application.name") + "Index";
    }

    /**
     * 健康探针。
     *
     * <p>返回 204 与空响应体：健康检查只关心状态码，不需要任何内容。
     * 用 {@code void} + {@code @ResponseStatus(NO_CONTENT)} 而不是返回一个
     * {@code 200} 字面值，是因为前者在 HTTP 语义上更准确——没有响应体就不该声明 content-length。
     */
    @GetMapping("/health")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void health() {
    }
}

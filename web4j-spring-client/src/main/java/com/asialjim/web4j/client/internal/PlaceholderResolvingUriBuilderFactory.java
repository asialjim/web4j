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
package com.asialjim.web4j.client.internal;

import org.springframework.core.env.Environment;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.util.Map;
import java.util.Objects;

/**
 * 在 URI 模板展开前解析 {@code ${...}} 占位符。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>{@code @HttpExchange(url = "${base.user}")} 里的 {@code ${...}} 对 Spring 来说
 * 只是普通字符——{@code URI.create("${base.user}/user")} 会直接抛
 * {@code IllegalArgumentException: Illegal character in path}。
 *
 * <p>而 {@code @HttpExchange} 的 url 不能由我们改写（注解不可变），
 * <b>拦截器也来不及</b>——{@code ClientHttpRequestInterceptor} 拿到的
 * {@code HttpRequest} 里 URI 已经构造完成，构造失败的话拦截器根本不会被调用。
 *
 * <h2>为什么这一层可行</h2>
 *
 * <pre>{@code
 * @HttpExchange(url = "${base.user}")           ← 注解，原样
 *        ↓
 * HttpRequestValues.uriTemplate = "${base.user}/user/123"    ← 仍是字符串
 *        ↓
 * UriBuilderFactory.expand(uriTemplate, vars)   ← 这里！我们解析占位符
 *        ↓
 * URI.create("https://api.example.com/user/123")  ← 合法
 * }</pre>
 *
 * <p>关键在于 {@code uriTemplate} 到 {@code URI} 之间必经这个工厂，
 * 而我们能替换它（{@code RestClient.Builder.uriBuilderFactory(...)}）。
 *
 * <h2>为什么继承而不用装饰器</h2>
 *
 * <p>{@link org.springframework.web.util.UriBuilderFactory} 只有两个方法，
 * 但真正被调用的是继承自 {@code UriTemplateHandler} 的 {@code expand} 重载。
 * 逐个委托比自己重写编码规则安全——编码模式、变量展开的边界情况都由 Spring 处理。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class PlaceholderResolvingUriBuilderFactory extends DefaultUriBuilderFactory {

    private final Environment environment;

    /**
     * @param environment 环境，用于解析占位符
     */
    public PlaceholderResolvingUriBuilderFactory(Environment environment) {
        this.environment = Objects.requireNonNull(environment, "environment 不能为空");
    }

    @Override
    public UriBuilder uriString(String uriTemplate) {
        return super.uriString(resolve(uriTemplate));
    }

    @Override
    public UriBuilder builder() {
        return super.builder();
    }

    @Override
    public URI expand(String uriTemplate, Map<String, ?> uriVars) {
        return super.expand(resolve(uriTemplate), uriVars);
    }

    @Override
    public URI expand(String uriTemplate, Object... uriVars) {
        return super.expand(resolve(uriTemplate), uriVars);
    }

    /**
     * 解析占位符。
     *
     * <p>用 {@code resolvePlaceholders} 而不是 {@code resolveRequiredPlaceholders}：
     * 后者对找不到的占位符抛异常，而这里的 uriTemplate 可能含有 URI 模板变量
     * （{@code {id}} 这种单花括号），不该被当成配置占位符。
     *
     * @param uriTemplate URI 模板
     * @return 解析后的模板；输入为 {@code null} 时原样返回
     */
    private String resolve(String uriTemplate) {
        if (uriTemplate == null)
            return null;
        return this.environment.resolvePlaceholders(uriTemplate);
    }
}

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
package com.asialjim.web4j.client.webclient.adapter;

import com.asialjim.web4j.client.adapter.WebClientHttpExchangeAdapterFactory;
import com.asialjim.web4j.client.annotation.MicroServiceClient;
import com.asialjim.web4j.client.internal.InternalCallSigner;
import com.asialjim.web4j.client.internal.PlaceholderResolvingUriBuilderFactory;
import org.springframework.core.env.Environment;
import org.springframework.lang.Nullable;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.support.WebClientAdapter;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.invoker.HttpExchangeAdapter;

import java.util.Objects;

/**
 * 用 {@link WebClient} 实现 adapter 工厂。
 *
 * <h2>两个 Builder</h2>
 *
 * <ul>
 *   <li><b>负载均衡那个</b>（{@code @LoadBalanced}）—— 微服务客户端用。
 *       baseUrl 只写 {@code http://<service>}，由 Spring Cloud LoadBalancer
 *       解析成真实实例地址。web4j 不碰注册中心。</li>
 *   <li><b>普通那个</b> —— 普通客户端用。地址直接取自 {@code @HttpExchange}。</li>
 * </ul>
 *
 * <p>两个 Builder 都先 {@code clone()} 再改：Spring 的 Builder 是共享实例，
 * 不 clone 的话多个客户端的 baseUrl 会互相覆盖。
 *
 * <p><b>响应式栈的注意点</b>：{@code ExchangeFilterFunction} 加在
 * {@code WebClient.Builder} 上，而 {@code WebClient} 一经 {@code build()} 就不可变。
 * 所以每个客户端各自 build 一份，不能共享同一个 {@code WebClient} 实例。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class WebClientHttpExchangeAdapterFactoryImpl extends WebClientHttpExchangeAdapterFactory {

    private final WebClient.Builder loadBalancedBuilder;
    private final WebClient.Builder plainBuilder;
    private final InternalCallSigner signer;
    private final Environment environment;

    /**
     * @param loadBalancedBuilder {@code @LoadBalanced} 的 Builder，可为 {@code null}
     * @param plainBuilder        普通 Builder
     * @param signer              <b>调用方自己</b>的签名器；{@code null} 表示不签名
     * @param environment         用于解析 baseUrl 里的占位符
     */
    public WebClientHttpExchangeAdapterFactoryImpl(WebClient.Builder loadBalancedBuilder,
                                                   WebClient.Builder plainBuilder,
                                                   @Nullable InternalCallSigner signer,
                                                   Environment environment) {
        this.loadBalancedBuilder = loadBalancedBuilder;
        this.plainBuilder = Objects.requireNonNull(plainBuilder, "plainBuilder 不能为空");
        this.signer = signer;
        this.environment = Objects.requireNonNull(environment, "environment 不能为空");
    }

    @Override
    public HttpExchangeAdapter build(@Nullable MicroServiceClient client, @Nullable HttpExchange exchange) {
        if (client == null)
            return WebClientAdapter.create(plain(exchange));

        return WebClientAdapter.create(loadBalanced(client));
    }

    /**
     * 普通客户端：baseUrl 取自 {@code @HttpExchange}，占位符在这里解析。
     *
     * <p>没有 url 时用裸 Builder：{@code @HttpExchange} 的每个方法都写了完整地址
     * 时是合法的，此时不需要 baseUrl。
     *
     * @param exchange 注解，可为 {@code null}
     * @return WebClient
     */
    private WebClient plain(@Nullable HttpExchange exchange) {
        WebClient.Builder builder = this.plainBuilder.clone()
                .uriBuilderFactory(new PlaceholderResolvingUriBuilderFactory(this.environment));

        if (exchange == null)
            return builder.build();

        // 类级 url 里的 ${...} 由 UriBuilderFactory 在展开时解析，
        // 这里只把绝对地址设成 baseUrl（相对路径说明方法级自己写全）
        String url = firstNonBlank(exchange.url(), exchange.value());
        if (StringUtils.hasText(url)) {
            String resolved = this.environment.resolvePlaceholders(url);
            if (resolved.contains("://"))
                builder.baseUrl(resolved);
        }

        return builder.build();
    }

    /**
     * @param first  第一个候选
     * @param second 第二个候选
     * @return 首个非空值；都没有返回 {@code null}
     */
    private static String firstNonBlank(String first, String second) {
        if (StringUtils.hasText(first))
            return first;
        return StringUtils.hasText(second) ? second : null;
    }

    /**
     * 微服务客户端：baseUrl 只写服务名，由负载均衡解析。
     *
     * @param client 注解
     * @return WebClient
     */
    private WebClient loadBalanced(MicroServiceClient client) {
        String serviceName = client.value();

        if (!StringUtils.hasText(serviceName))
            throw new IllegalStateException(
                    "@MicroServiceClient 缺少服务名，无法构造微服务客户端");

        if (this.loadBalancedBuilder == null)
            throw new IllegalStateException("""
                    容器里没有 @LoadBalanced WebClient.Builder，无法构建微服务客户端 %s。
                    服务名不是地址，需要 Spring Cloud LoadBalancer 才能解析。
                    请引入 spring-cloud-starter-loadbalancer。""".formatted(serviceName));

        return this.loadBalancedBuilder.clone()
                .baseUrl("http://" + serviceName)
                .filter(new WebClientInternalCallFilter(this.signer))
                .build();
    }
}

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
package com.asialjim.web4j.client.adapter;

import com.asialjim.web4j.client.annotation.MicroServiceClient;
import org.springframework.lang.Nullable;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.invoker.HttpExchangeAdapter;

/**
 * 把 {@code @HttpExchange} 接口变成可调用的 adapter。
 *
 * <h2>为什么这是一个 SPI 而不是实现</h2>
 *
 * <p>"怎么发 HTTP"取决于运行环境：阻塞的 {@code RestClient}、响应式的
 * {@code WebClient}，将来可能还有别的。抽象层不该替使用方选。
 *
 * <p>本模块只定义这个接口和两个类型标记（{@link RestClientHttpExchangeAdapterFactory} /
 * {@link WebClientHttpExchangeAdapterFactory}），具体实现由环境模块提供——
 * 比如 {@code web4j-spring-client-restclient} 用 {@code @LoadBalanced RestClient.Builder}
 * 构建，从而接上 Spring Cloud LoadBalancer。
 *
 * <h2>一个方法，两种分支</h2>
 *
 * <p>两个参数都来自客户端接口上的注解，按 {@code client} 是否为 {@code null} 分流：
 *
 * <ul>
 *   <li><b>{@code client == null}</b> —— 普通客户端。baseUrl 取自
 *       {@code exchange.url()}，实现方要解析其中的 {@code ${...}} 占位符，
 *       用不带负载均衡的 Builder 构建</li>
 *   <li><b>{@code client != null}</b> —— 微服务客户端。{@link MicroServiceClient#value()
 *       服务名}拼成 {@code http://<service>} 交给负载均衡，{@code exchange} 只用于
 *       路径，不参与 baseUrl</li>
 * </ul>
 *
 * <p>为什么传注解实例而不是字符串：实现方可能还需要注解上的其他信息（将来的超时、
 * 重试策略），而且 {@code null} 与空串表达"不是微服务客户端"不如传注解本身清楚。
 *
 * <p>为什么 {@code exchange} 也要传：<b>普通客户端的 baseUrl 就在它上面</b>。
 * 只传 {@code client} 的话，实现方拿不到 {@code @HttpExchange(url = "...")}，
 * 也就没法解析占位符。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface HttpExchangeAdapterFactory {

    /**
     * 构建 adapter。
     *
     * @param client   接口上的 {@code @MicroServiceClient}；不是微服务客户端时为 {@code null}
     * @param exchange 接口上的 {@code @HttpExchange}，提供普通客户端的 baseUrl
     * @return adapter
     */
    HttpExchangeAdapter build(@Nullable MicroServiceClient client, @Nullable HttpExchange exchange);
}

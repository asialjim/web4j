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

import com.asialjim.web4j.client.internal.PlaceholderResolvingUriBuilderFactory;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.support.WebClientAdapter;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 响应式栈下的占位符 baseUrl。
 *
 * <p>与 RestClient 版本同样的场景，用来确认两个环境的行为一致——
 * {@code PlaceholderResolvingUriBuilderFactory} 是共用的，但
 * {@code WebClient} 的 URI 构建路径和 {@code RestClient} 不完全相同，
 * 需要各自验证。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class PlaceholderBaseUrlTest {

    @HttpExchange(url = "${local.base}")
    interface GreetingClient {

        @GetExchange("/hello/{name}")
        String hello(@PathVariable("name") String name);
    }

    private HttpServer server;

    private final AtomicReference<String> receivedPath = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/", exchange -> {
            this.receivedPath.set(exchange.getRequestURI().getPath());
            byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        this.server.start();
    }

    @AfterEach
    void stopServer() {
        if (this.server != null)
            this.server.stop(0);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + this.server.getAddress().getPort();
    }

    private GreetingClient client(boolean withFactory) {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("local.base", baseUrl());

        WebClient.Builder builder = WebClient.builder();
        if (withFactory)
            builder.uriBuilderFactory(new PlaceholderResolvingUriBuilderFactory(environment));

        return HttpServiceProxyFactory.builderFor(WebClientAdapter.create(builder.build()))
                .build()
                .createClient(GreetingClient.class);
    }

    @Test
    @DisplayName("类级 url 的占位符被解析成真实地址")
    void resolvesPlaceholderInClassLevelUrl() {
        String result = client(true).hello("world");

        assertThat(result).isEqualTo("ok");
        assertThat(this.receivedPath.get()).isEqualTo("/hello/world");
    }

    @Test
    @DisplayName("没有 UriBuilderFactory 时同样写法会失败")
    void failsWithoutUriBuilderFactory() {
        GreetingClient client = client(false);

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> client.hello("world")))
                .hasMessageContaining("local.base");
    }
}

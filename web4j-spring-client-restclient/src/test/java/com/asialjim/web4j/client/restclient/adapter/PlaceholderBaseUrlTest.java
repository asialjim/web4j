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
package com.asialjim.web4j.client.restclient.adapter;

import com.asialjim.web4j.client.internal.PlaceholderResolvingUriBuilderFactory;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 {@code @HttpExchange(url = "${...}")} 能被解析成真实地址。
 *
 * <p>这是整个 {@link PlaceholderResolvingUriBuilderFactory} 存在的理由。
 * 用真实 HTTP 服务而不是 mock：要证明的是"URI 真的被构造出来了"，
 * 而 mock 会在构造之前就拦下请求，测不出这一层。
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

    private GreetingClient client(String baseUrl) {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("local.base", baseUrl);

        RestClient restClient = RestClient.builder()
                .uriBuilderFactory(new PlaceholderResolvingUriBuilderFactory(environment))
                .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(GreetingClient.class);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + this.server.getAddress().getPort();
    }

    @Test
    @DisplayName("类级 url 的占位符被解析成真实地址")
    void resolvesPlaceholderInClassLevelUrl() {
        String result = client(baseUrl()).hello("world");

        assertThat(result).isEqualTo("ok");
        assertThat(this.receivedPath.get()).isEqualTo("/hello/world");
    }

    @Test
    @DisplayName("没有 UriBuilderFactory 时同样写法会失败")
    void failsWithoutUriBuilderFactory() {
        RestClient restClient = RestClient.builder().build();

        GreetingClient client = HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(GreetingClient.class);

        // Spring 把 {local.base} 当成 URI 模板变量，找不到对应值就抛。
        // 无论哪种解释，没有 UriBuilderFactory 时的结果都是失败——
        // 这正是它存在的理由
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> client.hello("world")))
                .hasMessageContaining("local.base");
    }
}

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

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.util4j.crypto.HmacUtil;
import com.asialjim.web4j.client.internal.InternalCallSigner;
import com.asialjim.web4j.internal.InternalCallHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link WebClientInternalCallFilter} 的两个职责：签名、错误还原。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class WebClientInternalCallFilterTest {

    private static final byte[] SECRET = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final String SERVICE = "caller-service";

    private static ClientRequest request(String path) {
        return ClientRequest.create(HttpMethod.GET, URI.create("http://stock-service" + path)).build();
    }

    /**
     * 记录收到的请求，返回指定响应。
     */
    private static ExchangeFunction next(ClientResponse response, AtomicReference<ClientRequest> captured) {
        return req -> {
            captured.set(req);
            return Mono.just(response);
        };
    }

    @Test
    @DisplayName("给请求加签名头")
    void addsSignatureHeaders() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(
                new InternalCallSigner(SECRET, SERVICE));
        AtomicReference<ClientRequest> captured = new AtomicReference<>();

        filter.filter(request("/api/stock/123"),
                        next(ClientResponse.create(HttpStatus.OK).build(), captured))
                .block();

        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().headers().getFirst(InternalCallHeaders.KEY)).isNotBlank();
        assertThat(captured.get().headers().getFirst(InternalCallHeaders.SIGNATURE)).isNotBlank();
    }

    @Test
    @DisplayName("签名覆盖 method 与已展开的 path")
    void signatureBindsMethodAndPath() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(
                new InternalCallSigner(SECRET, SERVICE));
        AtomicReference<ClientRequest> captured = new AtomicReference<>();

        filter.filter(request("/api/stock/123"),
                        next(ClientResponse.create(HttpStatus.OK).build(), captured))
                .block();

        String key = captured.get().headers().getFirst(InternalCallHeaders.KEY);
        String signature = captured.get().headers().getFirst(InternalCallHeaders.SIGNATURE);

        String expected = HmacUtil.hmacSha256Base64(
                SECRET, key + "\n" + "GET" + "\n" + "/api/stock/123");

        assertThat(signature).isEqualTo(expected);
    }

    @Test
    @DisplayName("没有签名器时不加头，但仍检查响应")
    void skipsSignatureWithoutSigner() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(null);
        AtomicReference<ClientRequest> captured = new AtomicReference<>();

        filter.filter(request("/api/stock"),
                        next(ClientResponse.create(HttpStatus.OK).build(), captured))
                .block();

        assertThat(captured.get().headers().getFirst(InternalCallHeaders.KEY)).isNull();
    }

    @Test
    @DisplayName("200 但 x-res-status 是 400 时抛异常")
    void errorHeaderTriggersException() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(null);

        ClientResponse error = ClientResponse.create(HttpStatus.OK)
                .header(InternalCallHeaders.RES_STATUS, "400")
                .header(InternalCallHeaders.RES_CODE, "STD.STOCK.NOT.ENOUGH")
                .header(InternalCallHeaders.RES_MSG, "库存不足")
                .build();

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                BusinessException.class,
                () -> filter.filter(request("/api/stock"), next(error, new AtomicReference<>())).block()))
                .hasMessage("库存不足");
    }

    @Test
    @DisplayName("真实 4xx 也抛异常")
    void realErrorStatusTriggersException() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(null);

        ClientResponse error = ClientResponse.create(HttpStatus.NOT_FOUND).build();

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                BusinessException.class,
                () -> filter.filter(request("/api/stock"), next(error, new AtomicReference<>())).block()))
                .isNotNull();
    }

    @Test
    @DisplayName("正常响应原样返回")
    void passesThroughSuccess() {
        WebClientInternalCallFilter filter = new WebClientInternalCallFilter(null);

        ClientResponse ok = ClientResponse.create(HttpStatus.OK)
                .header(InternalCallHeaders.RES_STATUS, "200")
                .build();

        ClientResponse result = filter.filter(request("/api/stock"), next(ok, new AtomicReference<>())).block();

        assertThat(result).isNotNull();
        assertThat(result.statusCode()).isEqualTo(HttpStatus.OK);
    }
}

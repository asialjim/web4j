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

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.web4j.internal.InternalCallHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 响应头到异常的还原规则。
 *
 * <p>这个类被 {@code RestClient} 和 {@code WebClient} 两个实现共用，出错会同时
 * 污染两条路径——所以用例覆盖的是协议细节（Base64 编码、状态码优先级），
 * 不是某个实现的内部逻辑。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class InternalResultDecoderTest {

    private static Function<String, List<String>> headers(Map<String, String> values) {
        return name -> {
            String value = values.get(name);
            return value == null ? List.of() : List.of(value);
        };
    }

    private static Map<String, String> errorHeaders(int status, String code, String message) {
        Map<String, String> headers = new HashMap<>();
        headers.put(InternalCallHeaders.RES_STATUS, String.valueOf(status));
        if (code != null)
            headers.put(InternalCallHeaders.RES_CODE, code);
        if (message != null)
            headers.put(InternalCallHeaders.RES_MSG, encode(message));
        return headers;
    }

    private static String encode(String message) {
        return Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("2xx 不抛异常")
    void successDoesNotThrow() {
        Map<String, String> headers = new HashMap<>();
        headers.put(InternalCallHeaders.RES_STATUS, "200");

        assertThatCode(() -> InternalResultDecoder.checkError(200, headers(headers)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("没有 x-res-status 时用真实状态码")
    void fallsBackToRealStatus() {
        assertThatThrownBy(() -> InternalResultDecoder.checkError(500, headers(Map.of())))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("x-res-status 优先于真实状态码")
    void headerStatusWins() {
        // HTTP 200 但头里说 400
        assertThatThrownBy(() -> InternalResultDecoder.checkError(200,
                headers(errorHeaders(400, "STD.STOCK.NOT.ENOUGH", "库存不足"))))
                .isInstanceOf(BusinessException.class)
                .hasMessage("库存不足");
    }

    @Test
    @DisplayName("消息从 Base64 解码，不是直接读原文")
    void decodesBase64Message() {
        assertThatThrownBy(() -> InternalResultDecoder.checkError(200,
                headers(errorHeaders(400, "X", "库存不足，请稍后再试"))))
                .isInstanceOf(BusinessException.class)
                .hasMessage("库存不足，请稍后再试");
    }

    @Test
    @DisplayName("消息里的换行能跨过 HTTP 头的限制")
    void decodesMessageWithNewlines() {
        String message = "第一行\n第二行\r\n第三行";

        assertThatThrownBy(() -> InternalResultDecoder.checkError(200,
                headers(errorHeaders(500, "X", message))))
                .isInstanceOf(BusinessException.class)
                .hasMessage(message);
    }

    @Test
    @DisplayName("不是合法 Base64 时退回原文")
    void fallsBackToRawMessage() {
        Map<String, String> headers = new HashMap<>();
        headers.put(InternalCallHeaders.RES_STATUS, "400");
        headers.put(InternalCallHeaders.RES_MSG, "对端没用 Base64 编码");

        assertThatThrownBy(() -> InternalResultDecoder.checkError(200, headers(headers)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("对端没用 Base64 编码");
    }

    @Test
    @DisplayName("没有消息时用业务码当消息")
    void fallsBackToCode() {
        Map<String, String> headers = new HashMap<>();
        headers.put(InternalCallHeaders.RES_STATUS, "400");
        headers.put(InternalCallHeaders.RES_CODE, "STD.STOCK.NOT.ENOUGH");

        assertThatThrownBy(() -> InternalResultDecoder.checkError(200, headers(headers)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("STD.STOCK.NOT.ENOUGH");
    }
}

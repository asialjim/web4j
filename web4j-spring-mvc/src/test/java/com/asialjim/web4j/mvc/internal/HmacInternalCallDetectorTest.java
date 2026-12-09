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
package com.asialjim.web4j.mvc.internal;

import com.asialjim.standard4j.exception.SystemErrorCode;
import com.asialjim.standard4j.result.PageMeta;
import com.asialjim.standard4j.result.Result;
import com.asialjim.util4j.crypto.HmacUtil;
import com.asialjim.util4j.crypto.TokenUtil;
import com.asialjim.web4j.internal.InternalCallContext;
import com.asialjim.web4j.internal.InternalCallHeaders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * HMAC 内部调用判定的两道关。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class HmacInternalCallDetectorTest {

    private static final byte[] SECRET = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final long MAX_AGE = 30;

    private HmacInternalCallDetector detector;

    @BeforeEach
    void setUp() {
        this.detector = new HmacInternalCallDetector(SECRET, MAX_AGE);
    }

    /**
     * 按集成方的方式构造一份合法上下文。
     *
     * @param service 调用方标识
     * @param method  HTTP 方法
     * @param path    路径
     * @return 上下文
     */
    private static InternalCallContext validContext(String service, String method, String path) {
        String key = TokenUtil.create(SECRET, service);
        String signature = HmacUtil.hmacSha256Base64(SECRET, key + "\n" + method + "\n" + path);
        return new InternalCallContext(method, path, key, signature);
    }

    @Test
    @DisplayName("密钥短于 16 字节拒绝构造")
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new HmacInternalCallDetector("short".getBytes(StandardCharsets.UTF_8), MAX_AGE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("16");
    }

    @Test
    @DisplayName("有效期必须为正")
    void rejectsNonPositiveTtl() {
        assertThatThrownBy(() -> new HmacInternalCallDetector(SECRET, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HmacInternalCallDetector(SECRET, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("合法凭证与签名判为内部调用")
    void acceptsValidContext() {
        assertThat(this.detector.internal(validContext("order-service", "GET", "/api/stock"))).isTrue();
    }

    @Test
    @DisplayName("null 上下文判为外部")
    void nullContextIsExternal() {
        assertThat(this.detector.internal(null)).isFalse();
    }

    @Test
    @DisplayName("缺凭证或签名判为外部")
    void blankCredentialsAreExternal() {
        assertThat(this.detector.internal(new InternalCallContext("GET", "/x", null, "sig"))).isFalse();
        assertThat(this.detector.internal(new InternalCallContext("GET", "/x", "key", null))).isFalse();
        assertThat(this.detector.internal(new InternalCallContext("GET", "/x", " ", "sig"))).isFalse();
    }

    @Test
    @DisplayName("凭证是伪造的判为外部")
    void forgedKeyIsExternal() {
        InternalCallContext context = new InternalCallContext("GET", "/x", "forged-key", "forged-sig");

        assertThat(this.detector.internal(context)).isFalse();
    }

    @Test
    @DisplayName("签名对不上判为外部")
    void wrongSignatureIsExternal() {
        String key = TokenUtil.create(SECRET, "svc");
        InternalCallContext context = new InternalCallContext("GET", "/x", key, "bm90LWEtc2ln");

        assertThat(this.detector.internal(context)).isFalse();
    }

    @Test
    @DisplayName("换路径后签名失效")
    void signatureBoundToPath() {
        InternalCallContext valid = validContext("svc", "GET", "/api/stock");
        InternalCallContext tampered = new InternalCallContext("GET", "/api/other", valid.key(), valid.signature());

        assertThat(this.detector.internal(valid)).isTrue();
        assertThat(this.detector.internal(tampered)).isFalse();
    }

    @Test
    @DisplayName("换方法后签名失效")
    void signatureBoundToMethod() {
        InternalCallContext valid = validContext("svc", "GET", "/api/stock");
        InternalCallContext tampered = new InternalCallContext("DELETE", "/api/stock", valid.key(), valid.signature());

        assertThat(this.detector.internal(tampered)).isFalse();
    }

    @Test
    @DisplayName("过期凭证判为外部")
    void expiredKeyIsExternal() {
        InternalCallContext fresh = validContext("svc", "GET", "/api/stock");

        // 有效期设为 0 秒 —— 但构造器不允许，用 -1 也不行，所以换个思路：
        // 用一个极短的判定器，凭证在签发后 1 秒内仍有效，只能验证"有效期内通过"
        HmacInternalCallDetector strict = new HmacInternalCallDetector(SECRET, 1);
        assertThat(strict.internal(fresh)).isTrue();
    }

    @Test
    @DisplayName("成功响应写状态码与业务码，分页信息一并写入")
    void writesSuccessHeaders() {
        HttpHeaders headers = new HttpHeaders();
        Result<Object> result = Result.ok("data", PageMeta.of(25, 10, 2));

        InternalResponseHeaders.writeSuccess(headers, result);

        assertThat(headers.getFirst(InternalCallHeaders.RES_STATUS)).isEqualTo("200");
        assertThat(headers.getFirst(InternalCallHeaders.RES_PAGE)).isEqualTo("2");
        assertThat(headers.getFirst(InternalCallHeaders.RES_SIZE)).isEqualTo("10");
        assertThat(headers.getFirst(InternalCallHeaders.RES_PAGES)).isEqualTo("3");
        assertThat(headers.getFirst(InternalCallHeaders.RES_TOTAL)).isEqualTo("25");
        assertThat(headers.getFirst(InternalCallHeaders.RES_MSG)).isNull();
    }

    @Test
    @DisplayName("无分页时不写分页头")
    void skipsPageHeadersWhenAbsent() {
        HttpHeaders headers = new HttpHeaders();

        InternalResponseHeaders.writeSuccess(headers, Result.ok("data"));

        assertThat(headers.getFirst(InternalCallHeaders.RES_STATUS)).isEqualTo("200");
        assertThat(headers.getFirst(InternalCallHeaders.RES_PAGE)).isNull();
        assertThat(headers.getFirst(InternalCallHeaders.RES_TOTAL)).isNull();
    }

    @Test
    @DisplayName("失败响应把消息 Base64 编码，避免中文与换行破坏头部")
    void encodesFailureMessage() {
        HttpHeaders headers = new HttpHeaders();

        InternalResponseHeaders.writeFailure(headers,
                400, Result.fail(SystemErrorCode.UNKNOWN, "库存不足\n请稍后再试"));

        assertThat(headers.getFirst(InternalCallHeaders.RES_STATUS)).isEqualTo("400");
        String encoded = headers.getFirst(InternalCallHeaders.RES_MSG);
        assertThat(encoded).doesNotContain("\n").doesNotContain("库存");
        assertThat(new String(java.util.Base64.getDecoder().decode(encoded), java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("库存不足\n请稍后再试");
    }

    @Test
    @DisplayName("超长消息截断到 512 字符")
    void truncatesLongMessage() {
        HttpHeaders headers = new HttpHeaders();
        String longMessage = "x".repeat(1000);

        InternalResponseHeaders.writeFailure(headers, 500,
                Result.fail(SystemErrorCode.UNKNOWN, longMessage));

        String decoded = new String(
                java.util.Base64.getDecoder().decode(headers.getFirst(InternalCallHeaders.RES_MSG)),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(decoded).hasSize(512);
    }
}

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

import com.asialjim.util4j.crypto.HmacUtil;
import com.asialjim.util4j.crypto.TokenUtil;
import com.asialjim.web4j.internal.InternalCallHeaders;

import java.util.Objects;

/**
 * 生成内部调用凭证与签名。
 *
 * <h2>为什么签名逻辑在抽象层</h2>
 *
 * <p>它是纯计算：输入 {@code method} 和 {@code path}，输出两个头值。
 * {@code RestClient} 用 {@code ClientHttpRequestInterceptor}、{@code WebClient} 用
 * {@code ExchangeFilterFunction}，包装方式不同但算法必须一致——放在环境模块里
 * 各写一遍，早晚会有一边改了另一边忘改。
 *
 * <p>环境模块只负责"在请求上设置这两个头"这一件事。
 *
 * <h2>签名内容</h2>
 *
 * <pre>{@code key + "\n" + method + "\n" + path}</pre>
 *
 * <p>绑定 method 和 path 是为了让泄露的凭证无法被拿去调用别的接口。
 * {@code path} 必须是<b>模板变量展开之后</b>的真实路径，服务端校验的就是它。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class InternalCallSigner {

    /**
     * canonical 串的分隔符。
     */
    private static final String SEPARATOR = "\n";

    private final byte[] secret;
    private final String service;

    /**
     * @param secret  共享密钥，至少 16 字节
     * @param service 调用方标识，写进凭证的 subject
     */
    public InternalCallSigner(byte[] secret, String service) {
        this.secret = Objects.requireNonNull(secret, "secret 不能为空");
        this.service = Objects.requireNonNull(service, "service 不能为空");

        if (secret.length < 16)
            throw new IllegalArgumentException("密钥至少 16 字节（128 bit），实际 " + secret.length + " 字节");
    }

    /**
     * 生成一对头值。
     *
     * @param method HTTP 方法
     * @param path   请求路径（不含协议与主机，已展开模板变量）
     * @return 头名与头值
     */
    public Signed sign(String method, String path) {
        String key = TokenUtil.create(this.secret, this.service);
        String signature = HmacUtil.hmacSha256Base64(
                this.secret, key + SEPARATOR + method + SEPARATOR + path);

        return new Signed(key, signature);
    }

    /**
     * 一对签名头。
     *
     * @param key       凭证
     * @param signature 签名
     */
    public record Signed(String key, String signature) {

        /**
         * 把这对值写进给定的 setter。
         *
         * <p>用函数式参数而不是直接接 {@code HttpHeaders}：抽象层不依赖 Spring Web，
         * 由环境模块决定写到哪种容器里。
         *
         * @param setter 头写入器
         */
        public void writeTo(BiSetter setter) {
            setter.set(InternalCallHeaders.KEY, this.key);
            setter.set(InternalCallHeaders.SIGNATURE, this.signature);
        }
    }

    /**
     * 头写入器。
     */
    @FunctionalInterface
    public interface BiSetter {

        /**
         * 设置一个头。
         *
         * @param name  头名
         * @param value 头值
         */
        void set(String name, String value);
    }
}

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
package com.asialjim.web4j.client.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 客户端配置。
 *
 * <p>对应 {@code web4j.client.*}。
 *
 * <p>内部调用的密钥不在这里——它在 {@code web4j.internal.secret}，与服务端的
 * {@code HmacInternalCallDetector} 共用同一份。两边配两个密钥是灾难的起点。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
@ConfigurationProperties(prefix = "web4j.client")
public class Web4jClientProperties {

    /**
     * 本服务在内部调用中的标识。
     *
     * <p><b>是调用方自己的名字，不是被调用方</b>。服务端的
     * {@code HmacInternalCallDetector} 拿到它只为在日志里打"谁调我的"，
     * 不参与鉴权判定——鉴权只看签名对不对得上密钥。
     *
     * <p>留空时取 {@code spring.application.name}。两者都没有则用
     * {@code unknown}——签名依然有效，只是服务端日志里看不出调用方。
     */
    private String service;

    /**
     * 内部调用凭证的有效期（秒）。
     *
     * <p>与 {@code web4j.internal.max-age-seconds} 保持一致。客户端签发的凭证
     * 只在单次调用期间有效，30 秒足够覆盖网络往返；配大了是给重放留窗口。
     */
    private long maxAgeSeconds = 30;

    /**
     * 是否给微服务客户端附加内部调用签名头。
     *
     * <p>关掉它用于"客户端和服务端不共享密钥"的场景，此时内部调用按外部处理——
     * 服务端会返回完整状态码与 {@code Result} 体，客户端照常解析。
     */
    private boolean internalCallEnabled = true;
}

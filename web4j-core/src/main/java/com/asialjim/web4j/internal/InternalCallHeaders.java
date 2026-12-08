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
package com.asialjim.web4j.internal;

/**
 * 内部调用的请求头与响应头名称。
 *
 * <p>请求侧两个头由调用方（{@code web4j-client} 的拦截器）注入；响应侧的头
 * 由服务端在判定为内部调用后写出，让调用方不必解包 {@code Result} 就能读到
 * 状态码、业务码与分页信息。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface InternalCallHeaders {

    /**
     * 请求头：内部调用凭证。
     *
     * <p>由调用方用共享密钥签发，内含服务名与签发时间；服务端校验签名与时效。
     */
    String KEY = "x-internal-key";

    /**
     * 请求头：请求签名。
     *
     * <p>覆盖凭证、方法、路径，防止凭证被拿去调用别的接口。
     */
    String SIGNATURE = "x-internal-sig";

    /**
     * 响应头：原本应有的 HTTP 状态码。
     *
     * <p>内部调用固定回 200，真实状态码放在这里——避免调用方的 HTTP 客户端
     * 因为 4xx/5xx 抛异常，把「业务失败」变成「通信失败」。
     */
    String RES_STATUS = "x-res-status";

    /**
     * 响应头：业务码。
     */
    String RES_CODE = "x-res-code";

    /**
     * 响应头：业务消息，Base64 编码。
     */
    String RES_MSG = "x-res-msg";

    /**
     * 响应头：当前页。
     */
    String RES_PAGE = "x-res-page";

    /**
     * 响应头：每页条数。
     */
    String RES_SIZE = "x-res-size";

    /**
     * 响应头：总页数。
     */
    String RES_PAGES = "x-res-pages";

    /**
     * 响应头：总记录数。
     */
    String RES_TOTAL = "x-res-total";
}

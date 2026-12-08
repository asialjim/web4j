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

import com.asialjim.standard4j.result.PageMeta;
import com.asialjim.standard4j.result.Result;
import com.asialjim.web4j.internal.InternalCallHeaders;
import org.springframework.http.HttpHeaders;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 把 {@link Result} 的元信息写进响应头。
 *
 * <p>内部调用的响应体是<b>纯业务数据</b>，状态码、业务码、分页信息都在头里。
 * 这样调用方反序列化时直接得到业务对象，不用先解一层 {@code Result} 壳。
 *
 * <p><b>几个必须遵守的约束</b>：
 * <ul>
 *   <li>头值不能含换行，所以消息统一 Base64</li>
 *   <li>头有大小上限（Tomcat 默认 8KB），消息截断到 {@value #MAX_MESSAGE_LENGTH} 字符</li>
 *   <li><b>不放堆栈</b>：堆栈很容易撑爆头上限，且会把内部结构暴露给调用方。
 *       要堆栈凭 {@code x-trace-id} 去日志里捞</li>
 * </ul>
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class InternalResponseHeaders {

    /**
     * 消息最大长度（字符），超出部分丢弃。
     */
    private static final int MAX_MESSAGE_LENGTH = 512;

    private static final Base64.Encoder ENCODER = Base64.getEncoder();

    private InternalResponseHeaders() {
    }

    /**
     * 写成功响应头。
     *
     * @param headers 响应头
     * @param result  结果
     */
    public static void writeSuccess(HttpHeaders headers, Result<?> result) {
        headers.set(InternalCallHeaders.RES_STATUS, String.valueOf(result.status()));
        headers.set(InternalCallHeaders.RES_CODE, result.code());

        PageMeta page = result.page();
        if (page == null)
            return;

        headers.set(InternalCallHeaders.RES_PAGE, String.valueOf(page.currentPage()));
        headers.set(InternalCallHeaders.RES_SIZE, String.valueOf(page.pageSize()));
        headers.set(InternalCallHeaders.RES_PAGES, String.valueOf(page.totalPages()));
        headers.set(InternalCallHeaders.RES_TOTAL, String.valueOf(page.totalRecords()));
    }

    /**
     * 写失败响应头。
     *
     * @param headers  响应头
     * @param status   原本应有的 HTTP 状态码
     * @param result   结果，只取其 code 与 message
     */
    public static void writeFailure(HttpHeaders headers, int status, Result<?> result) {
        headers.set(InternalCallHeaders.RES_STATUS, String.valueOf(status));
        headers.set(InternalCallHeaders.RES_CODE, result.code());
        headers.set(InternalCallHeaders.RES_MSG, encodeMessage(result.message()));
    }

    /**
     * 编码消息：截断后 Base64。
     *
     * <p>用 Base64 而不是 {@code URLEncoder}：后者把空格转成 {@code +}，
     * 调用方必须知道该用 {@code URLDecoder} 才对得上，跨语言时容易错。
     *
     * @param message 原始消息
     * @return 编码后的值；消息为空时返回空串
     */
    private static String encodeMessage(String message) {
        if (message == null || message.isEmpty())
            return "";

        String truncated = message.length() > MAX_MESSAGE_LENGTH
                ? message.substring(0, MAX_MESSAGE_LENGTH)
                : message;

        return ENCODER.encodeToString(truncated.getBytes(StandardCharsets.UTF_8));
    }
}

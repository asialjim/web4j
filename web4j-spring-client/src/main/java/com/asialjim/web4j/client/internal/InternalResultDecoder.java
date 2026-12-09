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
import com.asialjim.standard4j.exception.ResCode;
import com.asialjim.standard4j.exception.SystemErrorCode;
import com.asialjim.web4j.internal.InternalCallHeaders;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * 把服务端写在响应头里的错误信息还原成异常。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>内部调用固定返回 HTTP 200，真实状态码与业务码在 {@code x-res-*} 头里——
 * 这是为了让容器和网关的"非 2xx 即故障"判断不误伤业务失败。代价是客户端的
 * HTTP 库认为一切正常，会把错误响应当成功解析。
 *
 * <p>本类检查这些头，有错就抛，让业务代码看到的仍然是一次"调用失败"的异常，
 * 而不是一个需要每处判断 {@code Result.success() == false} 的返回值。
 *
 * <p>抛的是 {@link BusinessException}，与本地抛出的异常同一个类型，跨服务的
 * 错误语义因此是通的。
 *
 * <h2>为什么接 {@link Function} 而不是 {@code HttpHeaders}</h2>
 *
 * <p>抽象层不依赖 Spring Web。{@code RestClient} 那边传
 * {@code headers::getOrEmpty}，{@code WebClient} 那边传 {@code headers::header}。
 *
 * <h2>只处理错误，不处理分页</h2>
 *
 * <p>分页信息不进响应头。服务端如果是分页查询，返回类型本就该显式声明成
 * {@code Result<List<T>>} 这类带分页语义的类型，而不是让框架从
 * {@code List} 自动包装——那样 {@code page} 只能靠副作用传递，客户端还得
 * 再猜回来。分页是业务语义，交给业务类型表达。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class InternalResultDecoder {

    private InternalResultDecoder() {
    }

    /**
     * 检查响应头，有错误就抛。
     *
     * @param status      真实 HTTP 状态码
     * @param headerReader 读头函数：头名 → 值列表
     * @throws BusinessException 响应头表示失败
     */
    public static void checkError(int status, Function<String, List<String>> headerReader) {

        int resolved = resolveStatus(status, headerReader);
        if (resolved < 400)
            return;

        String code = firstNonBlank(headerReader.apply(InternalCallHeaders.RES_CODE));
        String message = decodeMessage(firstNonBlank(headerReader.apply(InternalCallHeaders.RES_MSG)));

        ResCode resCode = ResultErrors.of(resolved, code);

        if (message == null)
            throw resCode.ex();

        throw resCode.ex(message);
    }

    /**
     * 解码错误消息。
     *
     * <p>服务端的 {@code InternalResponseHeaders.writeFailure} 会把消息做 Base64——
     * 中文和换行不能直接进 HTTP 头。不在这里解码的话，调用方看到的是
     * {@code 6LWE5LiN6Laz} 这种乱码。
     *
     * <p>解码失败时退回原文：对端可能是别的实现（没用 Base64），
     * 那种情况下原文就是可读的。
     *
     * @param encoded 头里的原始值
     * @return 解码后的消息；输入为空返回 {@code null}
     */
    private static String decodeMessage(String encoded) {
        if (encoded == null || encoded.isBlank())
            return null;
        try {
            return new String(Base64.getDecoder().decode(encoded.trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return encoded;
        }
    }

    /**
     * 状态码：先看 {@code x-res-status}，没有就退回真实状态码。
     *
     * @param status       HTTP 状态码
     * @param headerReader 读头函数
     * @return 状态码
     */
    private static int resolveStatus(int status, Function<String, List<String>> headerReader) {
        String fromHeader = firstNonBlank(headerReader.apply(InternalCallHeaders.RES_STATUS));
        if (fromHeader == null)
            return status;
        try {
            return Integer.parseInt(fromHeader.trim());
        } catch (NumberFormatException ignored) {
            return status;
        }
    }

    /**
     * @param values 头值列表
     * @return 第一个非空白值；没有返回 {@code null}
     */
    private static String firstNonBlank(List<String> values) {
        if (values == null)
            return null;
        for (String value : values) {
            if (value != null && !value.isBlank())
                return value;
        }
        return null;
    }

    /**
     * 把响应头里的错误码转成 {@link ResCode}。
     *
     * <p>服务端返回的是语义码字符串，客户端没法反查枚举——所以构造一个只带码与
     * 状态的临时 {@code ResCode}，让异常里保留原始信息而不是统统变成 500。
     */
    private record ResultErrors(int status, String code) implements ResCode {

        private static ResultErrors of(int status, String code) {
            return new ResultErrors(status, code == null
                    ? SystemErrorCode.INTERNAL_ERROR.getCode()
                    : code);
        }

        @Override
        public String getCode() {
            return this.code;
        }

        @Override
        public String getLabel() {
            return this.code;
        }

        @Override
        public int getStatus() {
            return this.status;
        }
    }
}

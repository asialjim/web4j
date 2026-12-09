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

import com.asialjim.web4j.client.internal.InternalCallSigner;
import com.asialjim.web4j.client.internal.InternalResultDecoder;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * 在 {@code RestClient} 请求上落实内部调用协议。
 *
 * <h2>为什么是 {@link ClientHttpRequestInterceptor}</h2>
 *
 * <p>签名覆盖 path，而这个 path 必须在<b>模板变量展开之后</b>才正确。
 * {@code @HttpExchange("/api/order/{id}")} 声明时是模板，真实请求是
 * {@code /api/order/123}，服务端校验的是后者。
 *
 * <p>{@code RestClient.Builder} 上的拦截器是构建期的，拿不到具体某次调用的 URI；
 * 本接口的 {@link #intercept} 拿到的 {@link HttpRequest} 已经带着展开后的
 * {@link HttpRequest#getURI() URI}。
 *
 * <h2>无论有没有密钥都要检查响应</h2>
 *
 * <p>服务端可能没配内部调用识别，那时它返回真实 HTTP 状态码；配上之后返回
 * 200 + {@code x-res-*} 头。两种情况都要能抛出异常，所以错误还原是无条件挂的，
 * 只有签名是有条件挂的。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class RestClientInternalCallInterceptor implements ClientHttpRequestInterceptor {

    private final InternalCallSigner signer;

    /**
     * @param signer 签名器；{@code null} 表示不签名，只做响应还原
     */
    public RestClientInternalCallInterceptor(InternalCallSigner signer) {
        this.signer = signer;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public ClientHttpResponse intercept(@NonNull HttpRequest request,
                                        byte @NonNull [] body,
                                        ClientHttpRequestExecution execution) throws IOException {

        sign(request);

        ClientHttpResponse response = execution.execute(request, body);

        InternalResultDecoder.checkError(response.getStatusCode().value(), response.getHeaders()::getOrEmpty);

        return response;
    }

    /**
     * 加签名头。
     *
     * @param request 请求
     */
    private void sign(HttpRequest request) {
        if (this.signer == null)
            return;

        String method = request.getMethod().name();
        String path = request.getURI().getPath();

        this.signer.sign(method, path).writeTo(request.getHeaders()::set);

        if (log.isDebugEnabled())
            log.debug("[web4j-client]-签名-method={} path={}", method, path);
    }
}

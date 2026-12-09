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

import com.asialjim.web4j.client.internal.InternalCallSigner;
import com.asialjim.web4j.client.internal.InternalResultDecoder;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;

/**
 * 在 {@code WebClient} 请求上落实内部调用协议。
 *
 * <h2>与 RestClient 版本的对应关系</h2>
 *
 * <table border="1">
 *   <caption>两个环境实现的对照</caption>
 *   <tr><th></th><th>RestClient</th><th>WebClient</th></tr>
 *   <tr><td>扩展点</td><td>{@code ClientHttpRequestInterceptor}</td>
 *       <td>{@link ExchangeFilterFunction}</td></tr>
 *   <tr><td>请求可变性</td><td>就地改头</td><td>{@link ClientRequest} 不可变，要 {@code from(...).build()}</td></tr>
 *   <tr><td>错误还原</td><td>同步抛</td><td>{@code Mono.error(...)}</td></tr>
 *   <tr><td>签名逻辑</td><td colspan="2">{@link InternalCallSigner}——同一份</td></tr>
 * </table>
 *
 * <h2>为什么签名拿的是 {@code request.url().getPath()}</h2>
 *
 * <p>{@code @HttpExchange("/api/order/{id}")} 声明时是模板，到这里已经展开成
 * {@code /api/order/123}。服务端的 {@code HmacInternalCallDetector} 校验的就是后者，
 * 两边必须看同一个值。
 *
 * <h2>错误还原为什么用 {@code flatMap} 而不是 {@code map}</h2>
 *
 * <p>{@code map} 里抛的异常会被 Reactor 包装成 {@code onError}，栈里多出
 * {@code Operators} 的噪声；{@code Mono.error(...)} 保留原始异常类型，
 * 业务侧 {@code onErrorResume(BusinessException.class, ...)} 能正确命中。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class WebClientInternalCallFilter implements ExchangeFilterFunction {

    private final InternalCallSigner signer;

    /**
     * @param signer 签名器；{@code null} 表示不签名，只做响应还原
     */
    public WebClientInternalCallFilter(InternalCallSigner signer) {
        this.signer = signer;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public Mono<ClientResponse> filter(@NonNull ClientRequest request, ExchangeFunction next) {
        return next.exchange(sign(request)).flatMap(this::checkError);
    }

    /**
     * 加签名头。
     *
     * <p>{@link ClientRequest} 不可变，所以这里返回一个新实例；
     * 没有签名器时原样返回，避免无谓的复制。
     *
     * @param request 原请求
     * @return 加过头的请求
     */
    private ClientRequest sign(ClientRequest request) {
        if (this.signer == null)
            return request;

        String method = request.method().name();
        String path = request.url().getPath();

        InternalCallSigner.Signed signed = this.signer.sign(method, path);

        if (log.isDebugEnabled())
            log.debug("[web4j-client]-签名-method={} path={}", method, path);

        return ClientRequest.from(request)
                .headers(headers -> signed.writeTo(headers::set))
                .build();
    }

    /**
     * 检查响应头，有错误就转成 {@code onError}。
     *
     * <p><b>抛错前必须释放响应体</b>：{@link ClientResponse} 持有连接缓冲，
     * 正常路径由下游 {@code bodyToMono} 之类的操作消费并释放；异常路径下游
     * 拿不到响应对象，不释放就是连接泄漏——高并发下很快耗尽连接池。
     *
     * @param response 响应
     * @return 原响应或错误信号
     */
    private Mono<ClientResponse> checkError(ClientResponse response) {
        try {
            InternalResultDecoder.checkError(
                    response.statusCode().value(), response.headers()::header);
            return Mono.just(response);
        } catch (Exception e) {
            return response.releaseBody().then(Mono.error(e));
        }
    }
}

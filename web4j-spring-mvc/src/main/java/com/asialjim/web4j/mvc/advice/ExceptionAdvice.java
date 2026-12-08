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
package com.asialjim.web4j.mvc.advice;

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.standard4j.result.Result;
import com.asialjim.web4j.exception.ExceptionMapper;
import com.asialjim.web4j.exception.ExceptionMapping;
import com.asialjim.web4j.exception.ExceptionMappingResolver;
import com.asialjim.web4j.internal.InternalCallContext;
import com.asialjim.web4j.internal.InternalCallDetector;
import com.asialjim.web4j.internal.InternalCallHeaders;
import com.asialjim.web4j.mvc.internal.InternalResponseHeaders;
import com.asialjim.web4j.mvc.support.RequestPaths;
import jakarta.servlet.http.HttpServletRequest;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;

/**
 * 全局异常处理。
 *
 * <p>把异常转成 {@link Result} 响应体，HTTP 状态码跟着异常自带的 {@code ResCode} 走。
 * 具体的映射规则在 {@link ExceptionMapper} 里，这里只做「取映射 → 写响应」。
 *
 * <p><b>为什么不填 {@code basePackages}</b>：{@link RestControllerAdvice} 不带范围属性时
 * 对所有 controller 生效，这正是全局异常处理需要的行为。它的属性是编译期固定的字符串
 * 数组，Spring 直接读取、不做表达式解析，所以没法用 SpEL 让使用方在运行期决定扫描范围。
 *
 * <p>需要限定生效范围的使用方，自己声明一个子类并带上 {@code basePackages}，
 * 再把本类的 {@code @ExceptionHandler} 复用或覆盖即可——库这边不预设任何包名。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@Order
@AllArgsConstructor
@RestControllerAdvice
public class ExceptionAdvice {

    /**
     * 异常映射调度器。
     */
    /**
     * 拆包装的最大层数。
     */
    private static final int MAX_UNWRAP_DEPTH = 2;

    /**
     * 异常映射调度器。
     */
    private final ExceptionMappingResolver exceptionMappingResolver;

    /**
     * 内部调用判定器。
     */
    private final InternalCallDetector internalCallDetector;

    /**
     * 兜底处理所有异常。
     *
     * <p>为什么用 {@code Throwable} 而不是逐个列出异常类：Spring 的异常分派按最具体匹配，
     * 这里作为唯一入口，把「挑哪个 mapper」的职责交给 {@link ExceptionMapper}，
     * 避免异常类型散落在 advice 和 mapper 两处。
     *
     * @param throwable 抛出的异常
     * @return 带状态码与统一响应体的响应
     */
    @ExceptionHandler(Throwable.class)
    public ResponseEntity<?> handle(Throwable throwable, HttpServletRequest request) {
        // Servlet 容器会把 Controller 抛出的 Error 包一层再交给 HandlerExceptionResolver，
        // 因为后者的入参类型是 Exception。不拆的话 VirtualMachineErrorMapper 永远命中不了，
        // OOM 会被归到 RuntimeException/Exception 分支变成 500。
        Throwable failure = unwrapError(throwable);

        ExceptionMapping<Object> mapping = this.exceptionMappingResolver.map(failure);
        Result<Object> result = mapping.result();

        logFailure(failure, mapping.status());

        // 用 RequestPaths 而不是 getMethod()/getRequestURI()：认证失败的请求是从安全框架
        // 的 Filter 转发过来的，直接读会拿到转发落点，内部调用的签名验证必然失败
        InternalCallContext context = new InternalCallContext(
                RequestPaths.methodOf(request),
                RequestPaths.pathOf(request),
                request.getHeader(InternalCallHeaders.KEY),
                request.getHeader(InternalCallHeaders.SIGNATURE));

        if (this.internalCallDetector.internal(context)) {
            // 内部调用：HTTP 200 + 元信息进头 + body 为 null
            // body 为 null 对应"该接口返回值为空"，调用方按原类型反序列化得到 null
            return ResponseEntity.ok()
                    .headers(headers -> InternalResponseHeaders.writeFailure(
                            headers, mapping.status(), result))
                    .body(null);
        }

        return ResponseEntity.status(mapping.status()).body(result);
    }

    /**
     * 记日志。
     *
     * <p>业务异常是预期内的分支，按 warn 记且不带堆栈；其余按 error 且带堆栈。
     *
     * @param throwable 异常
     * @param status    映射出的状态码
     */
    /**
     * 拆出被容器包装的 {@link Error}。
     *
     * <p>{@code @ExceptionHandler} 的解析链入参是 {@code Exception}，Controller 里抛出的
     * {@code Error} 会被容器包一层再交过来（Spring 6 之前是 {@code NestedServletException}，
     * 这个类在后续版本被移除，具体包装类型随版本变化）。所以这里不看包装类的类型，
     * 只看 cause 链上有没有 {@code Error}。
     *
     * <p><b>只拆 Error</b>：业务异常的 cause 也可能是异常（比如把下游的
     * {@code TimeoutException} 包进 {@code BusinessException}），那种情况要保留外层——
     * 外层才带着 ResCode，拆掉就丢了。
     *
     * <p>最多走 {@value #MAX_UNWRAP_DEPTH} 层，防止人为构造的超长 cause 链。
     *
     * @param throwable 容器交过来的异常
     * @return 原始 {@link Error}；没有则原样返回
     */
    private Throwable unwrapError(Throwable throwable) {
        Throwable current = throwable;

        for (int depth = 0; depth < MAX_UNWRAP_DEPTH; depth++) {
            Throwable cause = current.getCause();
            if (Objects.isNull(cause))
                return throwable;

            if (cause instanceof Error error)
                return error;

            current = cause;
        }
        return throwable;
    }

    private void logFailure(Throwable throwable, int status) {
        if (throwable instanceof BusinessException)
            log.warn("[web4j-ex]-处理-{} status={} message={}",
                    throwable.getClass().getSimpleName(), status, throwable.getMessage());
        else
            log.error("[web4j-ex]-处理-{} status={} message={}",
                    throwable.getClass().getSimpleName(), status, throwable.getMessage(), throwable);
    }
}

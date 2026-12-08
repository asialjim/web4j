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

import com.asialjim.standard4j.result.Result;
import com.asialjim.web4j.annotation.IgnoreWrapResult;
import com.asialjim.web4j.internal.InternalCallContext;
import com.asialjim.web4j.internal.InternalCallDetector;
import com.asialjim.web4j.internal.InternalCallHeaders;
import com.asialjim.web4j.mvc.internal.InternalResponseHeaders;
import com.asialjim.web4j.mvc.support.RequestPaths;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.BufferedImageHttpMessageConverter;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.protobuf.ProtobufHttpMessageConverter;
import org.springframework.http.converter.xml.SourceHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.lang.reflect.Method;
import java.util.Objects;

/**
 * 响应包装。
 *
 * <p>默认策略是<b>全包</b>：controller 返回的业务对象统一包成 {@link Result}。
 * 判定全部集中在 {@link #supports(MethodParameter, Class)}，{@link #beforeBodyWrite}
 * 只负责执行包装，不再重复判定。
 *
 * <p><b>不包装的情形</b>（任意一条命中即跳过）：
 * <ul>
 *   <li>标了 {@link IgnoreWrapResult}</li>
 *   <li>返回值已经是 {@link Result}——避免双层包装</li>
 *   <li>{@link ResponseEntity}：自带状态码与响应头，包了会破坏语义</li>
 *   <li>{@link StreamingResponseBody} / {@link ResponseBodyEmitter}：流式响应</li>
 *   <li>{@link Async}：异步方法，返回值在别的线程里产出</li>
 *   <li>{@code produces = text/event-stream}：SSE 长连接</li>
 *   <li>转换器是二进制/图片/Protobuf/XML 源：响应体不是 JSON，包不进 {@code Result}</li>
 * </ul>
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@RestControllerAdvice
public class ResponseAdvice implements ResponseBodyAdvice<Object> {

    /**
     * 内部调用判定器。
     */
    private final InternalCallDetector internalCallDetector;

    /**
     * @param internalCallDetector 内部调用判定器
     */
    public ResponseAdvice(InternalCallDetector internalCallDetector) {
        this.internalCallDetector = internalCallDetector;
    }

    /**
     * 判定某个返回值是否需要包装。
     *
     * <p>这里用一串扁平的「命中即 false」，而不是抽一个判定枚举——判定条件都是
     * 与 Spring 类型直接比对，没有需要拆出来单独测试的状态，扁平写法读起来更短。
     *
     * @param returnType    方法参数信息
     * @param converterType 将被使用的消息转换器类型
     * @return {@code true} 表示进入 {@link #beforeBodyWrite}
     */
    @Override
    public boolean supports(@SuppressWarnings("NullableProblems") MethodParameter returnType,
                            @SuppressWarnings("NullableProblems") Class<? extends HttpMessageConverter<?>> converterType) {
        //noinspection ConstantValue
        if (Objects.isNull(returnType))
            return false;

        Method method = returnType.getMethod();
        if (Objects.isNull(method))
            return false;

        // SSE 长连接：响应体是一条条事件，不能包成单个 Result
        RequestMapping requestMapping = method.getAnnotation(RequestMapping.class);
        if (Objects.nonNull(requestMapping)) {
            String[] produces = requestMapping.produces();
            //noinspection ConstantValue,RedundantLengthCheck
            if (Objects.nonNull(produces) && produces.length > 0) {
                for (String produce : produces) {
                    if (Objects.isNull(produce) || produce.trim().isEmpty())
                        continue;

                    if (produce.contains(MediaType.TEXT_EVENT_STREAM.getSubtype()))
                        return false;
                }
            }
        }

        if (method.isAnnotationPresent(IgnoreWrapResult.class))
            return false;

        if (method.isAnnotationPresent(Async.class))
            return false;

        // 异常处理器自己的返回值已经是 Result，交给 beforeBodyWrite 里的类型判断兜住
        if (exceptionHappen(returnType))
            return true;

        Class<?> parameterType = returnType.getParameterType();
        if (ResponseEntity.class.isAssignableFrom(parameterType))
            return false;

        if (StreamingResponseBody.class.isAssignableFrom(parameterType))
            return false;

        if (ResponseBodyEmitter.class.isAssignableFrom(parameterType))
            return false;

        if (Result.class.isAssignableFrom(parameterType))
            return false;

        // 转换器决定了响应体的形态：二进制、图片、Protobuf、XML 源都包不进 Result。
        // converterType 由 Spring 传入，正常不会为 null；为 null 时跳过这组判断即可，
        // 不要用 null 去调 isAssignableFrom。
        //noinspection ConstantValue
        if (Objects.nonNull(converterType)) {
            if (ByteArrayHttpMessageConverter.class.isAssignableFrom(converterType))
                return false;

            if (BufferedImageHttpMessageConverter.class.isAssignableFrom(converterType))
                return false;

            if (ProtobufHttpMessageConverter.class.isAssignableFrom(converterType))
                return false;

            //noinspection RedundantIfStatement
            if (SourceHttpMessageConverter.class.isAssignableFrom(converterType))
                return false;
        }

        return true;
    }

    /**
     * 判断当前是不是异常处理器方法。
     *
     * <p>异常处理器的返回值本身已经是 {@link Result}，不需要再包一层；
     * 返回 {@code true} 让它进入 {@link #beforeBodyWrite}，由那里的类型判断原样放行。
     *
     * @param returnType 方法参数信息
     * @return {@code true} 表示声明在异常 advice 上
     */
    private boolean exceptionHappen(MethodParameter returnType) {
        return ExceptionAdvice.class.isAssignableFrom(
                Objects.requireNonNull(returnType.getMethod()).getDeclaringClass());
    }

    /**
     * 把响应体包成 {@link Result}。
     *
     * <p>{@code beforeBodyWrite} 返回的值会<b>替换</b>原响应体，所以这里必须把
     * {@code body} 交出去——返回 {@code null} 等于把所有响应清空。
     *
     * <p>两种情况原样返回：
     * <ul>
     *   <li>{@code body} 已经是 {@link Result}：{@link #supports} 里
     *       {@link #exceptionHappen} 那条分支会放它进来，这里不能再包一层</li>
     *   <li>{@code body} 是 {@code null}：controller 返回了 null，包成
     *       {@code Result.ok(null)} 语义与"成功但无数据"一致，比返回裸 null 更明确</li>
     * </ul>
     *
     * @param body                原始响应体
     * @param returnType          方法参数信息
     * @param selectedContentType 选中的内容类型
     * @param selectedConverterType 选中的转换器类型
     * @param request             请求
     * @param response            响应
     * @return 替换后的响应体
     */
    @Override
    public @Nullable Object beforeBodyWrite(@Nullable Object body,
                                            @SuppressWarnings("NullableProblems") MethodParameter returnType,
                                            @SuppressWarnings("NullableProblems") MediaType selectedContentType,
                                            @SuppressWarnings("NullableProblems") Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                            @SuppressWarnings("NullableProblems") ServerHttpRequest request,
                                            @SuppressWarnings("NullableProblems") ServerHttpResponse response) {
        boolean internal = this.internalCallDetector.internal(contextOf(returnType, request));

        // 异常路径：ExceptionAdvice 已经写好状态码与响应头，body 就该是 null。
        // 这里不能包成 Result.ok(null)——那会把"失败"变成"成功但无数据"。
        if (internal && exceptionHappen(returnType))
            return body;

        Result<?> result = body instanceof Result<?> r ? r : Result.ok(body);

        if (!internal)
            return result;

        // 内部调用：元信息进头，body 只留业务数据
        InternalResponseHeaders.writeSuccess(response.getHeaders(), result);
        return result.data();
    }

    /**
     * 构造判定输入。
     *
     * @param returnType 方法参数信息
     * @param request    请求
     * @return 判定输入
     */
    private InternalCallContext contextOf(MethodParameter returnType, ServerHttpRequest request) {
        String method = returnType.getMethod() == null ? "" : "GET";
        String path = "";

        if (request instanceof ServletServerHttpRequest servlet) {
            var raw = servlet.getServletRequest();
            // 同 ExceptionAdvice：forward 之后直接读会拿到转发落点
            method = RequestPaths.methodOf(raw);
            path = RequestPaths.pathOf(raw);
        } else if (request != null) {
            path = request.getURI().getPath();
        }

        return new InternalCallContext(method, path,
                header(request, InternalCallHeaders.KEY),
                header(request, InternalCallHeaders.SIGNATURE));
    }

    /**
     * 取请求头。
     *
     * @param request 请求
     * @param name    头名
     * @return 头值，缺失为 {@code null}
     */
    private String header(ServerHttpRequest request, String name) {
        if (request == null)
            return null;
        return request.getHeaders().getFirst(name);
    }
}

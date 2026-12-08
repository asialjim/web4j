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
package com.asialjim.web4j.exception;

import com.asialjim.standard4j.exception.SystemErrorCode;
import com.asialjim.standard4j.result.Result;

/**
 * 错误：{@link Error} 及其子类，一律 500。
 *
 * <p>{@code Error} 是 {@link Throwable} 的另一条支线，与 {@code Exception} 平级——
 * {@code OutOfMemoryError}、{@code StackOverflowError}、{@code NoClassDefFoundError}
 * 都在这里。
 *
 * <p>这类问题通常无法在请求内恢复，能做的只有两件事：把堆栈写进日志、
 * 给调用方一个稳定的错误响应，而不是让容器吐出默认白页。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ErrorMapper implements ThrowableMapper<Error> {

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link Error}
     */
    @Override
    public Class<Error> throwClass() {
        return Error.class;
    }

    /**
     * @param ex 错误
     * @param <R> 响应体数据类型
     * @return 500 与系统错误码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(Error ex) {
        return new ExceptionMapping<>(SystemErrorCode.INTERNAL_ERROR.getStatus(),
                Result.fail(SystemErrorCode.INTERNAL_ERROR));
    }
}

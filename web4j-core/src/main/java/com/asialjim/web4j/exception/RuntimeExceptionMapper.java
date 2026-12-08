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
 * 未预期的运行时异常：一律 500，细节不外泄。
 *
 * <p>走到这里的通常是 {@code NullPointerException}、{@code IllegalArgumentException}
 * 这类<b>代码缺陷</b>，不是业务分支。它们的 message 对调用方毫无意义（甚至有害），
 * 所以只回一个稳定的系统错误码。
 *
 * <p>为什么单独给它一个策略而不交给 {@link ExceptionMapper}：运行时异常在排查时的
 * 优先级更高，日志里需要区分"代码炸了"和"下游返回了受检异常"两类情况。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class RuntimeExceptionMapper implements ThrowableMapper<RuntimeException> {

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link RuntimeException}
     */
    @Override
    public Class<RuntimeException> throwClass() {
        return RuntimeException.class;
    }

    /**
     * @param ex 运行时异常
     * @param <R> 响应体数据类型
     * @return 500 与系统错误码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(RuntimeException ex) {
        return new ExceptionMapping<>(SystemErrorCode.INTERNAL_ERROR.getStatus(),
                Result.fail(SystemErrorCode.INTERNAL_ERROR));
    }
}

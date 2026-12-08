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
 * 兜底映射：任何没有被专门策略认领的异常都按系统内部错误处理。
 *
 * <p>声明类型是 {@link Throwable}、{@link #order()} 取 {@link Integer#MAX_VALUE}，
 * 保证它排在最后且能接住所有异常家族。
 *
 * <p><b>细节不外泄</b>：这里刻意不使用异常自带的 message。未识别的异常可能是
 * {@code NullPointerException}、SQL 异常之类，把内部信息透给调用方既不安全也没用——
 * 排查靠日志，响应体只给一个稳定的系统错误码。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ThrowMapper implements ThrowableMapper<Throwable> {

    /**
     * 排在所有策略之后。
     *
     * @return {@link ThrowableMapper#FALLBACK_ORDER}
     */
    @Override
    public int order() {
        return FALLBACK_ORDER;
    }

    /**
     * 接住一切异常。
     *
     * @return {@link Throwable}
     */
    @Override
    public Class<Throwable> throwClass() {
        return Throwable.class;
    }

    /**
     * 统一映射成系统内部错误。
     *
     * @param throwable 未识别的异常
     * @param <R>       响应体数据类型
     * @return 500 与系统错误码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(Throwable throwable) {
        return new ExceptionMapping<>(SystemErrorCode.INTERNAL_ERROR.getStatus(),
                Result.fail(SystemErrorCode.INTERNAL_ERROR));
    }
}

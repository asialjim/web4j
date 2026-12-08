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
 * 受检异常：一律 500，细节不外泄。
 *
 * <p>接住那些<b>不是</b> {@link RuntimeException} 的 {@link Exception}——比如
 * {@code IOException}、{@code TimeoutException}、三方 SDK 抛出的受检异常。
 *
 * <p>继承链上是 {@link RuntimeExceptionMapper} 的下一层：查找时先试
 * {@code RuntimeException}，接不住才落到这里。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class ExceptionMapper implements ThrowableMapper<Exception> {

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link Exception}
     */
    @Override
    public Class<Exception> throwClass() {
        return Exception.class;
    }

    /**
     * @param ex 受检异常
     * @param <R> 响应体数据类型
     * @return 500 与系统错误码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(Exception ex) {
        return new ExceptionMapping<>(SystemErrorCode.INTERNAL_ERROR.getStatus(),
                Result.fail(SystemErrorCode.INTERNAL_ERROR));
    }
}

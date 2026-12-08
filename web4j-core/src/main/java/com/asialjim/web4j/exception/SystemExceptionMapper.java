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

import com.asialjim.standard4j.exception.ResCode;
import com.asialjim.standard4j.exception.SystemException;
import com.asialjim.standard4j.result.Result;

/**
 * 系统异常：状态码与响应码取异常自带的 {@link ResCode}，<b>文案不透传</b>。
 *
 * <p>与 {@link BusinessExceptionMapper} 的差别只在文案。系统异常往往由技术原因引发
 * （依赖超时、序列化失败、下游返回异常），{@code getMessage()} 里可能带类名、
 * SQL 片段、内网地址这类不该给外部看的内容，所以统一用 {@code ResCode} 的标准文案。
 *
 * <p>原始信息仍然留在日志里，排查时靠 {@code x-trace-id} 关联。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class SystemExceptionMapper implements ThrowableMapper<SystemException> {

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link SystemException}
     */
    @Override
    public Class<SystemException> throwClass() {
        return SystemException.class;
    }

    /**
     * 取异常自带的 {@code ResCode}，文案用标准描述。
     *
     * @param ex 系统异常
     * @param <R> 响应体数据类型
     * @return 状态码与响应体
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(SystemException ex) {
        return new ExceptionMapping<>(ex.resCode().getStatus(), Result.fail(ex.resCode()));
    }
}

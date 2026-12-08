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

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.standard4j.exception.ResCode;
import com.asialjim.standard4j.result.Result;

/**
 * 业务异常：状态码与响应码取异常自带的 {@link ResCode}，文案透传。
 *
 * <p>业务异常是<b>预期内</b>的分支——余额不足、状态不匹配、库存不够。
 * 它的 {@code message} 是给最终用户看的，所以透传；这也是与系统异常的关键区别。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class BusinessExceptionMapper implements ThrowableMapper<BusinessException> {

    /**
     * 排在使用方自定义策略之后、兜底之前。
     *
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link BusinessException}
     */
    @Override
    public Class<BusinessException> throwClass() {
        return BusinessException.class;
    }

    /**
     * 取异常自带的 {@code ResCode}，并透传自定义文案。
     *
     * @param ex 业务异常
     * @param <R> 响应体数据类型
     * @return 状态码与响应体
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(BusinessException ex) {
        ResCode resCode = ex.resCode();
        return new ExceptionMapping<>(resCode.getStatus(), Result.fail(resCode, ex.getMessage()));
    }
}

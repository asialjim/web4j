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

import com.asialjim.standard4j.exception.SimpleResCode;
import com.asialjim.standard4j.result.Result;

/**
 * JVM 资源耗尽：503，而不是 500。
 *
 * <p>覆盖 {@link VirtualMachineError} 整个分支——{@link OutOfMemoryError}、
 * {@link StackOverflowError}、{@link InternalError}、{@link UnknownError}。
 * 一个策略管四个，不用逐个写。
 *
 * <p><b>为什么是 503 而不是 500</b>：500 表示"这个请求引发了服务端的错误"，
 * 上游通常不会重试；503 表示"服务暂时不可用"，网关和负载均衡会摘流量、
 * 客户端可以退避重试。堆打满、栈溢出都属于后者——问题不在请求本身，
 * 而在实例已经不能干活了。
 *
 * <p>这个区别在真实故障里很关键：500 会让流量继续打进来，把一个已经
 * 濒死的实例彻底压垮。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class VirtualMachineErrorMapper implements ThrowableMapper<VirtualMachineError> {

    /**
     * JVM 资源耗尽。
     */
    private static final SimpleResCode VM_EXHAUSTED =
            SimpleResCode.of("STD.SYSTEM.VM.EXHAUSTED", "服务暂时不可用", 503);

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link VirtualMachineError}
     */
    @Override
    public Class<VirtualMachineError> throwClass() {
        return VirtualMachineError.class;
    }

    /**
     * @param ex JVM 级错误
     * @param <R> 响应体数据类型
     * @return 503 与专用业务码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(VirtualMachineError ex) {
        return new ExceptionMapping<>(VM_EXHAUSTED.getStatus(), Result.fail(VM_EXHAUSTED));
    }
}

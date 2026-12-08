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

import java.io.IOException;

/**
 * IO 异常：500，但用专用业务码。
 *
 * <p><b>为什么不用 503</b>：{@link IOException} 同时覆盖"下游调用超时"和
 * "本地临时文件写不进去"两种情况。前者是暂时性的、值得重试，后者重试一万次
 * 也没用。分不清就不该给上游一个"可以重试"的信号——500 更安全。
 *
 * <p>真正的价值在业务码：日志里看到 {@code STD.SYSTEM.IO.ERROR} 就知道是
 * IO 环节断的，不用去翻堆栈确认。原来它和空指针、序列化失败一起被归到
 * {@code STD.SYSTEM.INTERNAL.ERROR}，什么都看不出来。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class IOExceptionMapper implements ThrowableMapper<IOException> {

    /**
     * IO 失败。
     */
    private static final SimpleResCode IO_ERROR =
            SimpleResCode.of("STD.SYSTEM.IO.ERROR", "系统内部错误", 500);

    /**
     * @return {@link ThrowableMapper#BUILT_IN_ORDER}
     */
    @Override
    public int order() {
        return BUILT_IN_ORDER;
    }

    /**
     * @return {@link IOException}
     */
    @Override
    public Class<IOException> throwClass() {
        return IOException.class;
    }

    /**
     * @param ex IO 异常
     * @param <R> 响应体数据类型
     * @return 500 与 IO 专用业务码
     */
    @Override
    public <R> ExceptionMapping<R> doMapping(IOException ex) {
        return new ExceptionMapping<>(IO_ERROR.getStatus(), Result.fail(IO_ERROR));
    }
}

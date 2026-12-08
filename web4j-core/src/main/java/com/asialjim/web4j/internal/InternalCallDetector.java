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
package com.asialjim.web4j.internal;

/**
 * 判定一次请求是否为内部（微服务）调用。
 *
 * <p><b>失败必须返回 {@code false}</b>：调用方拿到的是完整的外部响应，
 * 与普通外部请求完全一致。不返回 401 是刻意的——那等于告诉攻击者"你被识别了"，
 * 他可以继续试探签名格式；走外部路径则让他零收益、零信息。
 *
 * <p>实现方可以组合多个信号（凭证、网络、端口），但每一个都必须是不可伪造的。
 * 任何来自请求头、Cookie、查询参数且<b>未经签名验证</b>的值都不能作为依据。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface InternalCallDetector {

    /**
     * 未启用内部调用识别时的默认实现。
     *
     * <p>全部请求按外部处理——这是安全默认，也是关闭该能力的方式。
     */
    InternalCallDetector NEVER = context -> false;

    /**
     * 判定。
     *
     * @param context 判定输入
     * @return {@code true} 表示内部调用
     */
    boolean internal(InternalCallContext context);
}

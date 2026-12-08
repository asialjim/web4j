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

import java.util.Objects;

/**
 * 单类异常的映射策略。
 *
 * <p>一个实现负责一种异常（或一个异常家族）到 {@link ExceptionMapping} 的转换。
 * 使用者按需实现并注册成 Bean，{@link ExceptionMapper} 会收集并按 {@link #order()}
 * 排序后逐个尝试。
 *
 * <p><b>泛型与运行时匹配的关系</b>：{@code T} 只是给实现方用的编译期便利，
 * 运行期靠 {@link #throwClass()} 返回值做类型判断——因为泛型会擦除，
 * 没法通过反射拿回 {@code T} 的真实类型。
 *
 * @param <T> 本策略负责的异常类型
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public interface ThrowableMapper<T extends Throwable> {

    /**
     * 使用方自定义策略的默认顺序。
     *
     * <p>比 {@link #BUILT_IN_ORDER} 小，所以使用方注册同类型策略时不用显式设
     * {@code order} 就天然优先，内置的只作为默认行为。
     */
    int CUSTOM_ORDER = 0;

    /**
     * 内置策略的顺序：排在使用方自定义策略之后、兜底策略之前。
     *
     * <p>使用方想覆盖内置行为，注册自己的同类型策略即可——不设 order 就命中自己的。
     */
    int BUILT_IN_ORDER = Integer.MAX_VALUE - 1;

    /**
     * 兜底策略的顺序：最后尝试。
     */
    int FALLBACK_ORDER = Integer.MAX_VALUE;

    /**
     * 同一异常类型有多个策略时的排序权重，值小的先试。
     *
     * @return 排序权重
     */
    default int order() {
        return CUSTOM_ORDER;
    }

    /**
     * 本策略负责的异常类型。
     *
     * <p>运行期用它与实际抛出的异常做 {@code isAssignableFrom} 判断，
     * 因此<b>声明父类型即可覆盖整个家族</b>（例如声明 {@code BusinessException}
     * 就能接住它所有子类）。
     *
     * @return 异常类型
     */
    Class<T> throwClass();

    /**
     * 判断本策略是否接得住这个异常。
     *
     * <p>方向是「本策略声明的类型 {@code isAssignableFrom} 实际异常类型」：
     * 声明 {@code BusinessException}，抛出 {@code OrderException extends BusinessException}
     * 时返回 {@code true}；反过来则只认完全相同的类型，家族覆盖就失效了。
     *
     * @param throwable 实际异常，可为 {@code null}
     * @return {@code true} 表示由本策略处理
     */
    private boolean support(Throwable throwable) {
        if (Objects.isNull(throwable))
            return false;

        return throwClass().isAssignableFrom(throwable.getClass());
    }

    /**
     * 尝试映射；接不住时返回 {@code null}，交由下一个策略或兜底处理。
     *
     * @param throwable 实际异常
     * @param <R>       响应体数据类型
     * @return 映射结果；{@code null} 表示本策略不负责
     */
    default <R> ExceptionMapping<R> mapping(Throwable throwable) {
        if (!support(throwable))
            return null;
        //noinspection unchecked
        return doMapping((T) throwable);
    }

    /**
     * 执行映射。
     *
     * @param t 已被 {@link #support(Throwable)} 确认可处理的异常
     * @param <R> 响应体数据类型
     * @return 映射结果
     */
    <R> ExceptionMapping<R> doMapping(T t);
}

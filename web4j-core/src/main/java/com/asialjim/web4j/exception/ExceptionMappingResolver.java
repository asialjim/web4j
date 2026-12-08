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
import com.asialjim.standard4j.exception.SystemErrorCode;
import com.asialjim.standard4j.result.Result;

import java.util.*;

/**
 * 异常映射的调度器：给定一个异常，解析出该用哪个 {@link ThrowableMapper}。
 *
 * <p>本类<b>不做映射</b>，只做"找到谁来做"。具体规则由注册进来的策略决定——
 * {@code standard4j} 的 {@link ResCode} 自带 {@code status()}，所以绝大多数策略
 * 只需要把异常身上的 {@code ResCode} 取出来即可，不需要维护"异常类型 → 状态码"的对照表。
 *
 * <p>职责两块：
 * <ol>
 *   <li>构造期：按 {@code throwClass()} 建索引，同一类型的策略按
 *       {@link ThrowableMapper#order()} 升序排列</li>
 *   <li>运行期：从异常的实际类型开始沿继承链向上，找到第一个接得住的策略</li>
 * </ol>
 *
 * <p>命名上刻意不叫 {@code ExceptionMapper}——{@code ExceptionMapper} 是
 * "处理 {@code java.lang.Exception} 的策略"，是众多策略中的一个，不是调度器。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class ExceptionMappingResolver {
    private final Map<Class<? extends Throwable>, List<ThrowableMapper<?>>> map;

    /**
     * 按异常类型建立索引。
     *
     * <p>构造期就把「异常类型 → 策略列表」摊平并排好序，运行期 {@link #map(Throwable)}
     * 只做一次哈希查找，不在请求路径上做排序。
     *
     * <p>同一异常类型有多个策略时按 {@link ThrowableMapper#order()} 升序排列，
     * 值小的先试。
     *
     * @param mappers 映射策略列表
     */
    public ExceptionMappingResolver(List<ThrowableMapper<?>> mappers) {
        Map<Class<? extends Throwable>, List<ThrowableMapper<?>>> tempMap = new HashMap<>();
        for (ThrowableMapper<?> mapper : mappers) {
            Class<? extends Throwable> throwClass = mapper.throwClass();
            tempMap.computeIfAbsent(throwClass, t -> new ArrayList<>()).add(mapper);
        }

        this.map = new HashMap<>();
        tempMap.forEach((k, list) -> {
            List<ThrowableMapper<?>> collection = list.stream().sorted(Comparator.comparingInt(ThrowableMapper::order)).toList();
            this.map.put(k, collection);
        });
    }


    /**
     * 把异常映射成响应。
     *
     * <p><b>查找顺序</b>：从异常的实际类型开始，沿 {@link Class#getSuperclass()} 向上，
     * 每一层都按 {@link ThrowableMapper#order()} 升序试一遍。先命中先返回。
     *
     * <p>为什么不能只查 {@code ex.getClass()}：{@code map} 的 key 是策略声明的
     * {@code throwClass()}，而策略声明的是<b>家族</b>（比如 {@code Throwable.class}）。
     * 只用精确类型查表的话，任何声明父类型的策略都永远命中不了——兜底策略会彻底失效。
     * 沿继承链向上找，才能让"声明父类型即可覆盖整个家族"这件事成立。
     *
     * <p>为什么只走类继承链、不走接口：{@link ThrowableMapper#throwClass()} 的类型上界是
     * {@link Throwable}，声明出来的必然是类，不会是接口。
     *
     * <p>代价是未命中时要多走几层父类。异常映射不在热点路径上，这点开销可以忽略；
     * 换来的是「最具体的策略优先」这个符合直觉的行为。
     *
     * @param ex 待映射的异常
     * @return 状态码与响应体
     */
    public ExceptionMapping<Object> map(Throwable ex) {
        if (Objects.isNull(ex))
            return fallback();

        Class<?> type = ex.getClass();
        while (Objects.nonNull(type)) {
            List<ThrowableMapper<?>> mappers = this.map.get(type);
            if (Objects.nonNull(mappers)) {
                for (ThrowableMapper<?> mapper : mappers) {
                    ExceptionMapping<Object> mapping = mapper.mapping(ex);
                    if (Objects.nonNull(mapping))
                        return mapping;
                }
            }
            type = type.getSuperclass();
        }

        return fallback();
    }

    /**
     * 兜底响应。
     *
     * <p>正常注册了 {@code ThrowMapper} 时走不到这里；留它是为了防止使用方
     * 自定义 mapper 列表时漏掉兜底，导致 {@link #map(Throwable)} 返回 {@code null}。
     *
     * @return 系统内部错误
     */
    private ExceptionMapping<Object> fallback() {
        return new ExceptionMapping<>(SystemErrorCode.INTERNAL_ERROR.getStatus(),
                Result.fail(SystemErrorCode.INTERNAL_ERROR));
    }

    /**
     * 仅取 HTTP 状态码，不构造响应体。
     *
     * @param ex 异常
     * @return HTTP 状态码
     */
    public int statusOf(Throwable ex) {
        return map(ex).status();
    }
}

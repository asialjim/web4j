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
import com.asialjim.standard4j.exception.SystemErrorCode;
import com.asialjim.standard4j.result.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ExceptionMappingResolver} 的调度规则。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class ExceptionMappingResolverTest {

    /**
     * 测试用异常，单独定义避免和内置 mapper 撞车。
     */
    private static class ParentException extends RuntimeException {
    }

    private static class ChildException extends ParentException {
    }

    private static class LeafException extends ChildException {
    }

    /**
     * 可配置 order 与状态的 mapper。
     */
    private record StubMapper(Class<? extends Throwable> type, int status, int order,
                              boolean skipped) implements ThrowableMapper<Throwable> {

        @Override
        public Class<Throwable> throwClass() {
            //noinspection unchecked
            return (Class<Throwable>) this.type;
        }

        @Override
        public int order() {
            return this.order;
        }

        @Override
        public <R> ExceptionMapping<R> doMapping(Throwable throwable) {
            if (this.skipped)
                return null;
            return new ExceptionMapping<>(this.status,
                    Result.fail(SystemErrorCode.UNKNOWN, "stub-" + this.status));
        }
    }

    @Test
    @DisplayName("命中自身类型")
    void matchesExactType() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(
                List.of(new StubMapper(ChildException.class, 418, ThrowableMapper.CUSTOM_ORDER, false)));

        ExceptionMapping<Object> mapping = resolver.map(new ChildException());

        assertThat(mapping.status()).isEqualTo(418);
    }

    @Test
    @DisplayName("沿父类向上查找")
    void walksUpSuperclassChain() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(
                List.of(new StubMapper(ParentException.class, 409, ThrowableMapper.CUSTOM_ORDER, false)));

        assertThat(resolver.map(new LeafException()).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("子类自己的 mapper 优先于父类的")
    void nearerTypeWins() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of(
                new StubMapper(ParentException.class, 409, ThrowableMapper.CUSTOM_ORDER, false),
                new StubMapper(ChildException.class, 418, ThrowableMapper.CUSTOM_ORDER, false)));

        assertThat(resolver.map(new LeafException()).status()).isEqualTo(418);
    }

    @Test
    @DisplayName("同类型多个 mapper 按 order 升序，小者先")
    void ordersWithinSameType() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of(
                new StubMapper(ChildException.class, 500, ThrowableMapper.FALLBACK_ORDER, false),
                new StubMapper(ChildException.class, 400, ThrowableMapper.CUSTOM_ORDER, false),
                new StubMapper(ChildException.class, 450, ThrowableMapper.BUILT_IN_ORDER, false)));

        assertThat(resolver.map(new ChildException()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("order 靠前但返回 null 时继续用后面的")
    void skipsMapperReturningNull() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of(
                new StubMapper(ChildException.class, 400, ThrowableMapper.CUSTOM_ORDER, true),
                new StubMapper(ChildException.class, 450, ThrowableMapper.BUILT_IN_ORDER, false)));

        assertThat(resolver.map(new ChildException()).status()).isEqualTo(450);
    }

    @Test
    @DisplayName("没有任何 mapper 命中时兜底 500")
    void fallsBackWhenNothingMatches() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of());

        ExceptionMapping<Object> mapping = resolver.map(new IllegalMonitorStateException());

        assertThat(mapping.status()).isEqualTo(SystemErrorCode.INTERNAL_ERROR.getStatus());
        assertThat(mapping.result().success()).isFalse();
    }

    @Test
    @DisplayName("null 走兜底而不是抛异常")
    void nullFallsBack() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of());

        assertThat(resolver.map(null).status()).isEqualTo(SystemErrorCode.INTERNAL_ERROR.getStatus());
    }

    @Test
    @DisplayName("空 mapper 列表可用")
    void emptyListIsUsable() {
        assertThat(new ExceptionMappingResolver(List.of()).map(new IOException()).status())
                .isEqualTo(SystemErrorCode.INTERNAL_ERROR.getStatus());
    }

    @Test
    @DisplayName("BusinessException 走内置 mapper")
    void builtInBusinessMapper() {
        ExceptionMappingResolver resolver = new ExceptionMappingResolver(List.of(
                new BusinessExceptionMapper()));

        ExceptionMapping<Object> mapping = resolver.map(
                new BusinessException(SystemErrorCode.INTERNAL_ERROR, "订单不存在"));

        assertThat(mapping.result().message()).isEqualTo("订单不存在");
        assertThat(mapping.status()).isGreaterThanOrEqualTo(400);
    }
}

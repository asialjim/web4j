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
package com.asialjim.web4j.mvc.config;

import com.asialjim.web4j.Web4jProperties;
import com.asialjim.web4j.exception.*;
import com.asialjim.web4j.internal.InternalCallDetector;
import com.asialjim.web4j.mvc.internal.HmacInternalCallDetector;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/**
 * {@code web4j} 的 MVC 侧装配。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@Configuration
@AllArgsConstructor
public class Web4jMvcConfiguration implements WebMvcConfigurer {

    /**
     * 内部调用配置。
     *
     * <p>用 {@link ObjectProvider} 而不是直接注入：本模块可能被单独引入（不经 starter），
     * 那时容器里没有配置 Bean。取不到就用默认值——{@code secret} 为空等于"关闭内部调用
     * 识别"，正是安全默认。
     */
    private final ObjectProvider<Web4jProperties> propertiesProvider;

    /**
     * 默认内容类型。
     *
     * @param configurer 内容协商配置
     */
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.defaultContentType(MediaType.APPLICATION_JSON);
    }


    /**
     * 内部调用判定器。
     *
     * <p>配置项：
     * <ul>
     *   <li>{@code web4j.internal.secret}：共享密钥的 Base64。<b>为空则关闭内部调用识别</b>，
     *       所有请求按外部处理——这是安全默认，也意味着升级后行为保持不变</li>
     *   <li>{@code web4j.internal.max-age-seconds}：凭证有效期，默认 30 秒</li>
     * </ul>
     *
     * <p>密钥不合法时<b>抛异常而不是降级</b>：配错了却悄悄关掉识别，
     * 运维会以为链路是受保护的。
     *
     * @return 判定器
     */
    @Bean
    public InternalCallDetector internalCallDetector() {

        Web4jProperties.Internal internalProperties = this.propertiesProvider
                .getIfAvailable(Web4jProperties::new)
                .getInternal();

        if (internalProperties.notConfigured()) {
            log.debug("[web4j-internal]-装配-未配置 web4j.internal.secret，内部调用识别关闭");
            return InternalCallDetector.NEVER;
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(internalProperties.getSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "web4j.internal.secret 不是合法的 Base64，请检查配置", e);
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-internal]-装配-内部调用识别已启用 maxAgeSeconds={}",
                    internalProperties.getMaxAgeSeconds());

        return new HmacInternalCallDetector(secret, internalProperties.getMaxAgeSeconds());
    }

    /**
     * 异常映射调度器。
     *
     * <p>策略来源两部分：
     * <ol>
     *   <li><b>使用方注册的</b>：容器里所有 {@link ThrowableMapper} Bean，默认 order 为
     *       {@link ThrowableMapper#CUSTOM_ORDER}，同类型时优先于内置策略</li>
     *   <li><b>内置的</b>：按 Java 异常层次各管一段，order 为
     *       {@link ThrowableMapper#BUILT_IN_ORDER}</li>
     * </ol>
     *
     * <p>内置六层，从具体到宽泛：
     * <pre>
     *   BusinessException   → 自带 ResCode，文案透传
     *   SystemException     → 自带 ResCode，文案用标准描述
     *   IOException         → 500，IO 专用业务码
     *   RuntimeException    → 500
     *   Exception           → 500（其余受检异常）
     *   VirtualMachineError → 503（OOM / StackOverflow，让网关摘流量）
     *   Error               → 500（{@code Error} 支线的其余分支）
     *   Throwable           → 兜底
     * </pre>
     *
     * <p>列表注入在没有候选者时得到空集合而不是失败，判空只是防御。
     *
     * @param customMappers 容器里的映射策略
     * @return 异常映射调度器
     */
    @Bean
    public ExceptionMappingResolver exceptionMappingResolver(List<ThrowableMapper<?>> customMappers) {
        List<ThrowableMapper<?>> all = new ArrayList<>();
        if (Objects.nonNull(customMappers))
            all.addAll(customMappers);

        // 内置策略的 order 是 BUILT_IN_ORDER，使用方注册的默认是 CUSTOM_ORDER（0），
        // 所以同类型时使用方的先命中——不需要 @Primary，也不需要剔除内置的
        all.add(new BusinessExceptionMapper());
        all.add(new SystemExceptionMapper());
        all.add(new IOExceptionMapper());
        all.add(new RuntimeExceptionMapper());
        all.add(new ExceptionMapper());
        all.add(new VirtualMachineErrorMapper());
        all.add(new ErrorMapper());
        all.add(new ThrowMapper());

        return new ExceptionMappingResolver(all);
    }

}

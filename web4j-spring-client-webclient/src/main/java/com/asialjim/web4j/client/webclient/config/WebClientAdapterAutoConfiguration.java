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
package com.asialjim.web4j.client.webclient.config;

import com.asialjim.web4j.client.registrar.Web4jClientRegistrar;
import com.asialjim.web4j.client.webclient.adapter.WebClientHttpExchangeAdapterFactoryImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * {@code WebClient} 实现的装配。
 *
 * <p>本模块是 {@code web4j-spring-client} 抽象的一个环境实现。抽象层不知道
 * 用阻塞还是响应式客户端，这里补上"响应式"那一半。
 *
 * <h2>与 RestClient 实现的关系</h2>
 *
 * <p>两个模块可以同时出现在 classpath 上——{@code Web4jClientRegistrar} 优先取
 * {@code WebClientHttpExchangeAdapterFactory}。同时引两个通常不是好主意：
 * 响应式栈里用阻塞客户端会卡住事件循环线程。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(WebClient.class)
@Import(LoadBalancedWebClientBuilderConfiguration.class)
public class WebClientAdapterAutoConfiguration {

    /**
     * 负载均衡 Builder 的 Bean 名。
     *
     * <p>按名字取而不是按 {@code @LoadBalanced} 这个 qualifier 找：那个注解没有 value，
     * qualifier 的解析规则（注解全类名 vs 简单名）随 Spring 版本浮动，而 bean 名由
     * {@code @ConditionalOnMissingBean(name = ...)} 固定，是稳定的契约。
     */
    private static final String LOAD_BALANCED_BEAN_NAME = "loadBalancedWebClientBuilder";

    /**
     * 响应式 adapter 工厂。
     *
     * @param beanFactory        容器
     * @param applicationContext 应用上下文
     * @return 工厂
     */
    @Bean
    @ConditionalOnMissingBean(WebClientHttpExchangeAdapterFactoryImpl.class)
    public WebClientHttpExchangeAdapterFactoryImpl webClientHttpExchangeAdapterFactory(
            BeanFactory beanFactory,
            ApplicationContext applicationContext,
            Environment environment) {

        WebClient.Builder plain = resolvePlainBuilder(beanFactory);

        WebClient.Builder loadBalanced = resolveLoadBalancedBuilder(beanFactory);

        if (loadBalanced == null && log.isDebugEnabled())
            log.debug("[web4j-client]-装配-没有 @LoadBalanced WebClient.Builder，微服务客户端将无法创建");

        return new WebClientHttpExchangeAdapterFactoryImpl(
                loadBalanced, plain,
                Web4jClientRegistrar.signerOf(applicationContext),
                environment);
    }

    /**
     * 取<b>普通</b>的 {@code WebClient.Builder}——排除带 {@code @LoadBalanced} 的那个。
     *
     * <p>两个坑：
     *
     * <ol>
     *   <li>{@code getBeanProvider(X.class).getIfAvailable(...)} 在存在多个同类型
     *       Bean 时抛 {@code NoUniqueBeanDefinitionException}，不是返回 {@code null}。
     *       用 {@code getBeanNamesForType} 自己挑更可控。</li>
     *   <li>只有一个 Builder 且它标了 {@code @LoadBalanced} 时，直接取就会拿到它——
     *       普通客户端因此也走负载均衡，把 {@code https://api.weixin.qq.com} 当服务名去解析。</li>
     * </ol>
     *
     * @param beanFactory 容器
     * @return 普通 Builder；容器里没有合适的就返回一个全新的
     */
    private static WebClient.Builder resolvePlainBuilder(BeanFactory beanFactory) {
        if (!(beanFactory instanceof ConfigurableListableBeanFactory listable))
            return WebClient.builder();

        for (String name : listable.getBeanNamesForType(WebClient.Builder.class)) {
            if (!LOAD_BALANCED_BEAN_NAME.equals(name))
                return listable.getBean(name, WebClient.Builder.class);
        }

        return WebClient.builder();
    }

    /**
     * 取 {@code @LoadBalanced WebClient.Builder}。
     *
     * @param beanFactory 容器
     * @return Builder；没有返回 {@code null}
     */
    private static WebClient.Builder resolveLoadBalancedBuilder(BeanFactory beanFactory) {
        if (!(beanFactory instanceof ConfigurableListableBeanFactory listable))
            return null;

        if (!listable.containsBean(LOAD_BALANCED_BEAN_NAME))
            return null;

        return listable.getBean(LOAD_BALANCED_BEAN_NAME, WebClient.Builder.class);
    }
}

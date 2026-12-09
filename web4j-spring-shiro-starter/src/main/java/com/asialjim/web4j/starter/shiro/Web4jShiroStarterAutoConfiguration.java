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
package com.asialjim.web4j.starter.shiro;

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.shiro.Web4jShiroFilter;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shiro starter：把 {@link Web4jShiroFilter} 接进官方 starter 的过滤器链。
 *
 * <p><b>基础设施全部交给 {@code shiro-spring-boot-web-starter}</b>——
 * {@code SecurityManager}、注解切面、{@code ShiroFilterFactoryBean} 都是它的。
 * 本模块只补两件它不知道的事：
 *
 * <ol>
 *   <li>把 {@code Web4jShiroFilter} 按名字注册进 {@code filters}</li>
 *   <li>用配置项 {@code web4j.shiro.filter-chain} 填 {@code filterChainDefinitionMap}</li>
 * </ol>
 *
 * <pre>{@code
 * web4j:
 *   shiro:
 *     filter-chain:
 *       /login: anon
 *       /health: anon
 *       /api/**: web4j
 * }</pre>
 *
 * <p><b>顺序敏感</b>：Shiro 先匹配先赢，配置里谁写在前面谁先生效。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(ShiroFilterFactoryBean.class)
@EnableConfigurationProperties(Web4jShiroStarterProperties.class)
public class Web4jShiroStarterAutoConfiguration {

    /**
     * Shiro 内置的放行 filter 名。
     */
    private static final String ANON_FILTER = "anon";

    /**
     * 兜底路径模式。
     */
    private static final String DEFAULT_PATTERN = "/**";

    /**
     * 注册器：把 web4j 的认证过滤器挂进官方 {@code ShiroFilterFactoryBean}。
     *
     * <p>必须是 {@code static @Bean}——它实现 {@code BeanPostProcessor}，容器要在
     * 早期就拿到它；非 static 会让配置类本身被提前实例化，连带依赖也提前初始化。
     *
     * @param filterProvider web4j 认证过滤器
     * @param properties     配置
     * @return 注册器
     */
    @Bean
    public static Web4jShiroFilterRegistrar web4jShiroFilterRegistrar(
            ObjectProvider<Web4jShiroFilter> filterProvider,
            Web4jShiroStarterProperties properties) {
        return new Web4jShiroFilterRegistrar(filterProvider, properties);
    }

    /**
     * 用配置项补上过滤器链。
     *
     * <p>官方 starter 提供的 {@code ShiroFilterFactoryBean} 不带
     * {@code filterChainDefinitionMap}——那是业务规则，它猜不了。这里用
     * {@code web4j.shiro.filter-chain} 补进去。
     *
     * <p>只在 {@code filter-chain} 非空时生效，<b>不覆盖使用方自己配的链</b>：
     * {@code @ConditionalOnMissingBean(name = "web4jFilterChainCustomizer")} 只是
     * 占位判断，真正的保护是"配置为空就什么都不做"。
     *
     * @param factory    官方提供的 ShiroFilterFactoryBean
     * @param properties 配置
     * @return 同一个工厂，便于链式
     */
    @Bean
    @ConditionalOnMissingBean(name = "web4jFilterChainApplier")
    public Web4jFilterChainApplier web4jFilterChainApplier(
            ShiroFilterFactoryBean factory,
            Web4jShiroStarterProperties properties,
            Web4jProperties web4jProperties) {

        Map<String, String> chain = buildFilterChain(properties, web4jProperties);

        if (chain.isEmpty()) {
            log.warn("[web4j-starter]-装配-Shiro 过滤链为空，所有请求将被放行。"
                    + "请配置 web4j.access.* 或 web4j.shiro.filter-chain");
            return new Web4jFilterChainApplier(factory, Map.of());
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-Shiro 过滤链 {} 条：{}", chain.size(), chain);

        return new Web4jFilterChainApplier(factory, chain);
    }

    /**
     * 把两处配置合成一条过滤器链。
     *
     * <p><b>顺序即优先级</b>——Shiro 先匹配先赢，所以：
     * <ol>
     *   <li><b>使用方显式配的</b> {@code web4j.shiro.filter-chain} 排最前，
     *       它们能用任意 filter（{@code anon} / {@code authc} / 业务自定义），
     *       也能覆盖下面两条</li>
     *   <li>{@code web4j.access.permit-all} → {@code anon}</li>
     *   <li>兜底 {@code /**} → {@value Web4jShiroFilter#NAME}，<b>名单外一律需登录</b></li>
     * </ol>
     *
     * <p>用 {@code putIfAbsent} 而不是 {@code put}：使用方显式写了同一个路径时以他的为准，
     * 不会被这里推导出来的规则覆盖。
     *
     * <p><b>兜底用 {@value Web4jShiroFilter#NAME} 而不是 Shiro 内置的 {@code authc}</b>：
     * {@code authc} 依赖 Shiro 自己的表单登录流程（{@code FormAuthenticationFilter}），
     * 而这里用的是 web4j 的凭证体系，两者对不上。
     *
     * @param properties      starter 配置
     * @param web4jProperties 访问规则
     * @return 合并后的过滤器链
     */
    private Map<String, String> buildFilterChain(Web4jShiroStarterProperties properties,
                                                 Web4jProperties web4jProperties) {

        Map<String, String> chain = new LinkedHashMap<>(properties.getFilterChain());

        for (String path : web4jProperties.getAccess().getPermitAll())
            chain.putIfAbsent(path, ANON_FILTER);

        // 名单外一律需登录
        chain.putIfAbsent(DEFAULT_PATTERN, Web4jShiroFilter.NAME);

        return chain;
    }
}

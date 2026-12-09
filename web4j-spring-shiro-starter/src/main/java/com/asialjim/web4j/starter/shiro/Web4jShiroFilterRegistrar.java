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
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.shiro.Web4jShiroFilter;
import jakarta.servlet.Filter;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.apache.shiro.web.filter.mgt.FilterChainManager;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 把 {@link Web4jShiroFilter} 按名字注册进官方的 {@link ShiroFilterFactoryBean}。
 *
 * <h2>为什么需要这个</h2>
 *
 * <p>官方的 {@code ShiroFilterFactoryBean} 有个 {@code filters} 属性，是
 * "名字 → Filter" 的池子。{@code filterChainDefinitionMap} 里写的
 * {@code "/api/**": "web4j"} 引用的就是这个名字。它没有自动收集
 * {@code Filter} Bean 的机制，所以得有人把我们的 filter 塞进去。
 *
 * <h2>时机：{@code afterSingletonsInstantiated}</h2>
 *
 * <p>必须在 {@code ShiroFilterFactoryBean.getObject()} 之前设置——
 * 那之后 {@link FilterChainManager} 就冻结了。同时不能太早。
 *
 * <p><b>曾经用 {@code BeanPostProcessor}，启动失败。</b>
 * BPP 创建得极早，构造它时会把 {@code ShiroAnnotationProcessorAutoConfiguration}
 * → {@code AuthorizationAttributeSourceAdvisor} → {@code SecurityManager}
 * → {@code missingRealm} 整条链提前拉起来，而那时
 * {@code Web4jShiroAutoConfiguration} 的 Realm 还没注册，
 * Shiro 直接报 "No bean of type Realm found"。
 *
 * <p>{@link SmartInitializingSingleton} 在所有单例实例化之后、Web 容器启动之前执行，
 * 两个约束都满足。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jShiroFilterRegistrar implements BeanPostProcessor, ApplicationContextAware {

    private ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!(bean instanceof ShiroFilterFactoryBean factory))
            return bean;

        // 就地 new，不注册成 Bean：ShiroFilterFactoryBean 会收集所有 Filter Bean，
        // 而 Web4jShiroFilter 需要 SecurityManager——它由这个工厂注入，形成循环
        Web4jShiroFilter filter = new Web4jShiroFilter(
                this.applicationContext.getBean(Web4jCredentialExtractor.class));

        Map<String, Filter> existing = factory.getFilters();
        Map<String, Filter> merged = Objects.isNull(existing) ? new HashMap<>() : new HashMap<>(existing);
        merged.put(Web4jShiroFilter.NAME, filter);
        factory.setFilters(merged);

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-注册-认证过滤器 名称={} 已有过滤器={}",
                    Web4jShiroFilter.NAME, Objects.isNull(existing) ? 0 : existing.size());

        // 过滤链也必须在这里写：ShiroFilterFactoryBean.getObject() 会构建
        // FilterChainManager 并冻结，之后 setFilterChainDefinitionMap 无效。
        // InitializingBean 的时机晚于 FilterRegistrationBean 取 getObject()，实测不生效
        Web4jShiroStarterProperties properties =
                this.applicationContext.getBean(Web4jShiroStarterProperties.class);
        Map<String, String> chain = buildChain(properties, factory.getFilterChainDefinitionMap());
        if (!chain.isEmpty()) {
            factory.setFilterChainDefinitionMap(chain);
            if (log.isDebugEnabled())
                log.debug("[web4j-starter]-注册-过滤链 {} 条：{}", chain.size(), chain);
        }

        return bean;
    }

    /**
     * 把两处配置合成一条过滤器链。
     *
     * @param properties starter 配置
     * @return 过滤器链
     */
    private Map<String, String> buildChain(Web4jShiroStarterProperties properties,
                                           Map<String, String> existing) {

        // 三份来源，优先级从高到低：
        // 1. 使用方在 web4j.shiro.filter-chain 里显式配的
        // 2. 工厂上已有的（使用方在别处 setFilterChainDefinitionMap 过）
        // 3. web4j.access.permit-all 推导出的 anon + /** 兜底
        Map<String, String> chain = new LinkedHashMap<>(properties.getFilterChain());

        chain.putIfAbsent(FilterFailureAttributes.FORWARD_PATH, "anon");

        Web4jProperties web4jProperties = this.applicationContext.getBean(Web4jProperties.class);
        for (String path : web4jProperties.getAccess().getPermitAll())
            chain.putIfAbsent(path, "anon");

        if (Objects.nonNull(existing)) {
            // /** 例外：ShiroFilterFactoryBean 在没人配置时自带一条 /**=authc，
            // 那是"未登录就跳登录页"的默认行为。原样保留的话它会压过我们推导出来的
            // anon 规则（Shiro 先匹配先赢，/** 会吃掉一切），结果是所有请求 302。
            // 所以 / 之外的照搬，/** 交给下面的兜底逻辑决定
            existing.forEach((path, filterName) -> {
                if (!"/**".equals(path))
                    chain.putIfAbsent(path, filterName);
            });
        }

        // 兜底：使用方没显式配 /** 时用 web4j（不是 Shiro 的 authc——那个走表单登录，
        // 和我们用令牌凭证的体系对不上）
        chain.putIfAbsent("/**", Web4jShiroFilter.NAME);

        return chain;
    }
}

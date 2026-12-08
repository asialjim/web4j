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

import com.asialjim.web4j.shiro.Web4jShiroFilter;
import jakarta.servlet.Filter;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 把 {@link Web4jShiroFilter} 按名字注册进官方的 {@link ShiroFilterFactoryBean}。
 *
 * <p>为什么用 {@link BeanPostProcessor} 而不是直接 {@code @Bean}：
 * <ul>
 *   <li>官方 starter 已经声明了 {@code ShiroFilterFactoryBean}，再声明一个会冲突</li>
 *   <li>{@code filters} 必须在 {@code getObject()} 之前设置——那之后
 *       {@code FilterChainManager} 已经建好，改不动了</li>
 * </ul>
 *
 * <p>{@code BeanPostProcessor} 的 {@code postProcessAfterInitialization} 正好在
 * "bean 初始化完成、尚未被使用"这个窗口里，是唯一能插进去的位置。
 *
 * <p>用 {@link ObjectProvider} 延迟取 {@link Web4jShiroFilter}：{@code BeanPostProcessor}
 * 初始化得很早，直接注入会导致它依赖的 Bean 被提前创建，破坏自动配置的顺序保证。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jShiroFilterRegistrar implements BeanPostProcessor {

    private final ObjectProvider<Web4jShiroFilter> filterProvider;
    private final Web4jShiroStarterProperties properties;

    /**
     * @param filterProvider web4j 认证过滤器
     * @param properties     配置
     */
    public Web4jShiroFilterRegistrar(ObjectProvider<Web4jShiroFilter> filterProvider,
                                     Web4jShiroStarterProperties properties) {
        this.filterProvider = Objects.requireNonNull(filterProvider, "filterProvider 不能为空");
        this.properties = Objects.requireNonNull(properties, "properties 不能为空");
    }

    @Override
    public Object postProcessAfterInitialization(@SuppressWarnings("NullableProblems") Object bean,
                                                 @SuppressWarnings("NullableProblems") String beanName) {

        if (!(bean instanceof ShiroFilterFactoryBean factory))
            return bean;

        Web4jShiroFilter filter = this.filterProvider.getIfAvailable();
        if (Objects.isNull(filter)) {
            log.warn("[web4j-starter]-注册-Web4jShiroFilter 不存在，认证过滤器未挂载");
            return bean;
        }

        Map<String, Filter> existing = factory.getFilters();
        Map<String, Filter> merged = existing == null ? new HashMap<>() : new HashMap<>(existing);
        merged.put(this.properties.getFilterName(), filter);
        factory.setFilters(merged);

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-注册-认证过滤器 名称={} 已有过滤器={}",
                    this.properties.getFilterName(), existing == null ? 0 : existing.size());

        return bean;
    }
}

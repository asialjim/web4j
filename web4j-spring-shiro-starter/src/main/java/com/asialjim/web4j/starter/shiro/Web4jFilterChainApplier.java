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

import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.springframework.beans.factory.InitializingBean;

import java.util.Map;
import java.util.Objects;

/**
 * 把配置里的过滤器链写进官方的 {@link ShiroFilterFactoryBean}。
 *
 * <p>实现 {@link InitializingBean}：{@code afterPropertiesSet()} 在 bean 初始化完成后调用，
 * 而 {@code ShiroFilterFactoryBean.getObject()} 是在首次取用时才执行——只要本 bean
 * 被容器及时创建，写入就早于 {@code getObject()}。
 *
 * <p><b>不覆盖已有的链</b>：使用方如果自己调过 {@code setFilterChainDefinitionMap}
 * （比如在别的配置类里），这里检测到非空就跳过。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
public class Web4jFilterChainApplier implements InitializingBean {

    private final ShiroFilterFactoryBean factory;
    private final Map<String, String> chain;

    /**
     * @param factory 官方的 Shiro 入口过滤器
     * @param chain   路径 → 过滤器名
     */
    public Web4jFilterChainApplier(ShiroFilterFactoryBean factory, Map<String, String> chain) {
        this.factory = Objects.requireNonNull(factory, "factory 不能为空");
        this.chain = chain == null ? Map.of() : chain;
    }

    @Override
    public void afterPropertiesSet() {
        if (this.chain.isEmpty())
            return;

        Map<String, String> existing = this.factory.getFilterChainDefinitionMap();
        if (existing != null && !existing.isEmpty()) {
            if (log.isDebugEnabled())
                log.debug("[web4j-starter]-装配-已有过滤器链 {} 条，跳过配置注入", existing.size());
            return;
        }

        this.factory.setFilterChainDefinitionMap(this.chain);

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-过滤器链已注入 {} 条", this.chain.size());
    }
}

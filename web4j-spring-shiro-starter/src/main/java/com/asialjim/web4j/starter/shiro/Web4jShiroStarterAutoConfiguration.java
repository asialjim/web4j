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
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Shiro starter 的装配。
 *
 * <p>只补一件官方 starter 不知道的事：把 {@code Web4jShiroFilter} 按名字放进
 * {@code ShiroFilterFactoryBean} 的 {@code filters}，并把
 * {@code web4j.access.permit-all} 翻译成 {@code anon} 规则。
 *
 * <p>{@code SecurityManager}、{@code LifecycleBeanPostProcessor}、
 * {@code ShiroFilterFactoryBean} 本身都由官方的
 * {@code shiro-spring-boot-web-starter} 提供，这里一件都不重复声明。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(ShiroFilterFactoryBean.class)
@EnableConfigurationProperties(Web4jShiroStarterProperties.class)
public class Web4jShiroStarterAutoConfiguration {

    /**
     * 注册器。
     *
     * <p><b>{@code static} 是必须的</b>：它是一个 {@code BeanPostProcessor}，
     * 容器必须在创建其他 Bean 之前就拿到它。非静态的 {@code @Bean} 方法要求
     * 配置类本身先实例化，而配置类的实例化又会触发它所有依赖……
     * 声明成 {@code static} 后 Spring 可以只调用这个方法，不必实例化配置类。
     *
     * @return 注册器
     */
    @Bean
    public static Web4jShiroFilterRegistrar web4jShiroFilterRegistrar() {
        return new Web4jShiroFilterRegistrar();
    }
}

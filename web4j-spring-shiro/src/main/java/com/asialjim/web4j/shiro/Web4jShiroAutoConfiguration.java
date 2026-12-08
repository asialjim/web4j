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
package com.asialjim.web4j.shiro;

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.session.SessionStore;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.realm.Realm;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.util.Base64;
import java.util.Objects;

/**
 * Shiro 侧装配：只提供 web4j 自己的三个部件。
 *
 * <p><b>不装配 Shiro 的基础设施</b>——{@code SecurityManager}、
 * {@code LifecycleBeanPostProcessor}、{@code AuthorizationAttributeSourceAdvisor}、
 * {@code DefaultAdvisorAutoProxyCreator}、{@code ShiroFilterFactoryBean} 全部由官方的
 * {@code shiro-spring-boot-web-starter} 提供。这里再声明一遍只会造成两套 Bean 定义
 * 互相覆盖，谁生效取决于装配顺序。
 *
 * <p>所以本模块只给三样东西：
 * <ul>
 *   <li>{@link Web4jAuthenticator} —— 凭证换会话的纯逻辑</li>
 *   <li>{@link Web4jShiroRealm} —— 官方 {@code SecurityManager} 会收集容器里的
 *       {@code Realm}，它自动生效</li>
 *   <li>{@link Web4jShiroFilter} —— 认证过滤器，由 starter 按名字注册进
 *       {@code ShiroFilterFactoryBean} 的 {@code filters}</li>
 * </ul>
 *
 * <p>要配路径规则，用官方的 {@code ShiroFilterFactoryBean}——本模块不碰它。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(Realm.class)
public class Web4jShiroAutoConfiguration {

    /**
     * 会话凭证的签名密钥配置项。
     */
    /**
     * 会话认证器。
     *
     * <p>未配置密钥时不注册，避免"装配完成但永远认证失败"。
     *
     * @param sessionStore              会话存储
     * @param propertiesProvider 配置，可为空
     * @return 认证器；未配置密钥时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticator web4jAuthenticator(
            SessionStore<Web4jSession> sessionStore,
            ObjectProvider<Web4jProperties> propertiesProvider) {

        Web4jProperties.Session sessionProperties = propertiesProvider
                .getIfAvailable(Web4jProperties::new)
                .getSession();

        if (sessionProperties.notConfigured()) {
            log.warn("[web4j-shiro]-装配-未配置 web4j.session.secret，会话认证不启用");
            return null;
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(sessionProperties.getSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("web4j.session.secret 不是合法的 Base64，请检查配置", e);
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-shiro]-装配-会话认证已启用");
        return new Web4jAuthenticator(sessionStore, secret);
    }

    /**
     * web4j 的 Shiro Realm。
     *
     * <p>官方的 {@code ShiroAutoConfiguration} 会收集容器里所有 {@code Realm} Bean
     * 装进 {@code SecurityManager}，所以这里只管声明。
     *
     * @param authenticator 会话认证器，可为 {@code null}
     * @return Realm；认证器不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jShiroRealm web4jShiroRealm(Web4jAuthenticator authenticator) {
        return Objects.isNull(authenticator) ? null : new Web4jShiroRealm(authenticator);
    }

    /**
     * 用 web4j 凭证做 Shiro 认证的过滤器。
     *
     * <p>只注册成 Bean，<b>不挂到过滤器链上</b>——由 starter 把它塞进官方
     * {@code ShiroFilterFactoryBean} 的 {@code filters}，路径规则仍由使用方在
     * {@code filterChainDefinitionMap} 里决定。
     *
     * @param extractor 凭证提取器
     * @return 认证过滤器
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jShiroFilter web4jShiroFilter(Web4jCredentialExtractor extractor) {
        return new Web4jShiroFilter(extractor);
    }
}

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
import com.asialjim.web4j.session.SessionStore;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.authz.Authorizer;
import org.apache.shiro.authz.ModularRealmAuthorizer;
import org.apache.shiro.realm.Realm;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.util.Base64;
import java.util.List;
import java.util.Objects;

/**
 * Shiro 侧的装配。
 *
 * <p>只提供三样东西：{@link Web4jAuthenticator}（会话认证）、{@link Authorizer}、
 * {@link Web4jShiroRealm}。其余全部交给官方
 * {@code shiro-spring-boot-web-starter}——{@code SecurityManager}、
 * {@code LifecycleBeanPostProcessor}、{@code ShiroFilterFactoryBean} 都由它提供。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(Realm.class)
public class Web4jShiroAutoConfiguration {

    /**
     * 会话凭证的签名密钥配置键，与 mvc / security 两条路径共用。
     */
    private static final String SESSION_SECRET = "web4j.session.secret";

    /**
     * 会话认证器。
     *
     * <p>缺 {@code SessionStore} 或密钥时返回 {@code null}——此时 Shiro 侧没有可用的
     * 认证器，Realm 也不会创建，应用启动会明确失败而不是静默放行所有请求。
     *
     * @param sessionStore       会话存储
     * @param propertiesProvider 配置
     * @return 认证器；条件不满足时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticator web4jAuthenticator(
            ObjectProvider<SessionStore<Web4jSession>> sessionStore,
            ObjectProvider<Web4jProperties> propertiesProvider) {

        SessionStore<Web4jSession> store = sessionStore.getIfAvailable();
        if (Objects.isNull(store)) {
            log.warn("[web4j-shiro]-装配-容器里没有 SessionStore，会话认证不可用");
            return null;
        }

        Web4jProperties.Session session = propertiesProvider
                .getIfAvailable(Web4jProperties::new)
                .getSession();

        if (session.notConfigured()) {
            log.warn("[web4j-shiro]-装配-未配置 {}，会话认证不可用", SESSION_SECRET);
            return null;
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(session.getSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(SESSION_SECRET + " 不是合法的 Base64，请检查配置", e);
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-shiro]-装配-会话认证已启用");
        return new Web4jAuthenticator(store, secret);
    }

    /**
     * 授权器。
     *
     * <p><b>为什么必须自己提供</b>：Shiro 3 的 {@code ShiroWebAutoConfiguration} 有个
     * {@code protected Authorizer authorizer()} 方法，但它没被注册成 Bean；而它的
     * {@code securityManager} 却按名字 {@code getBean("authorizer")} 去取。结果是启动报
     * {@code No bean named 'authorizer' available}。
     *
     * @param realms 容器里的 Realm，Shiro 自己收集
     * @return 授权器
     */
    @Bean
    @ConditionalOnMissingBean
    public Authorizer authorizer(List<Realm> realms) {
        ModularRealmAuthorizer authorizer = new ModularRealmAuthorizer();
        authorizer.setRealms(realms);
        return authorizer;
    }

    /**
     * Realm。
     *
     * <p>不能用 {@code @ConditionalOnBean(Web4jAuthenticator.class)}：那个 Bean 定义在
     * 同一个配置类里，{@code @ConditionalOnBean} 只看到"已注册"的定义，同类中后出现的
     * {@code @Bean} 方法此刻还没注册——条件永远不满足，Realm 不注册，
     * 于是 Shiro 报 {@code No bean of type Realm found}。
     *
     * @param authenticator 会话认证器
     * @return Realm
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jShiroRealm web4jShiroRealm(Web4jAuthenticator authenticator) {
        return new Web4jShiroRealm(
                Objects.requireNonNull(authenticator,
                        "没有 Web4jAuthenticator：请配置 " + SESSION_SECRET + " 并提供 SessionStore"));
    }
}

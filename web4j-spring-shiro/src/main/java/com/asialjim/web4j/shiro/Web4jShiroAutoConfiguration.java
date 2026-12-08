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

import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.session.SessionStore;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.mgt.SecurityManager;
import org.apache.shiro.realm.Realm;
import org.apache.shiro.spring.LifecycleBeanPostProcessor;
import org.apache.shiro.spring.security.interceptor.AuthorizationAttributeSourceAdvisor;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.springframework.aop.framework.autoproxy.DefaultAdvisorAutoProxyCreator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.util.Base64;
import java.util.Objects;

/**
 * Shiro 侧的自动装配。
 *
 * <p>装配六样东西：
 * <ol>
 *   <li>{@link Web4jShiroRealm} —— 把 web4j 的会话认证接成 Shiro 的 Realm</li>
 *   <li>{@link DefaultWebSecurityManager} —— 装上上面那个 Realm</li>
 *   <li>{@link LifecycleBeanPostProcessor} —— 让 Shiro 组件响应 Spring 生命周期</li>
 *   <li>{@link AuthorizationAttributeSourceAdvisor} + {@link DefaultAdvisorAutoProxyCreator}
 *       —— 让 {@code @RequiresRoles} / {@code @RequiresPermissions} 生效</li>
 *   <li>{@link Web4jShiroFilter} —— 用 web4j 的凭证做认证；需要在使用方的
 *       {@code filterChainDefinitionMap} 里按名字引用</li>
 * </ol>
 *
 * <p><b>{@link ShiroFilterFactoryBean} 不在这里</b>。它的 {@code filterChainDefinitionMap}
 * 是业务路径规则——哪些要认证、哪些放行、登录页在哪，库没法替使用方决定。更麻烦的是：
 * 如果库提供一个没配规则的 {@code ShiroFilterFactoryBean}，Shiro 的过滤链会是空的，
 * <b>所有请求直接放行且不报任何错</b>，比完全没有 Shiro 更危险。所以这里只在
 * javadoc 里给模板，强制使用方自己声明。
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
    private static final String SECRET_PROPERTY = "${web4j.session.secret:}";

    /**
     * Shiro 的生命周期钩子。
     *
     * <p><b>必须是 {@code static} 方法。</b>它实现 {@link org.springframework.beans.factory.config.BeanPostProcessor}，
     * 容器要在早期就拿到它；非 static 的 {@code @Bean} 方法会让配置类本身被提前实例化，
     * 连带它的依赖也提前初始化，容易出现"某些 Bean 还没就绪"的诡异顺序问题。
     *
     * @return 生命周期处理器
     */
    @Bean
    @ConditionalOnMissingBean
    public static LifecycleBeanPostProcessor lifecycleBeanPostProcessor() {
        return new LifecycleBeanPostProcessor();
    }

    /**
     * 会话认证器。
     *
     * <p>未配置密钥时不注册，避免"装配完成但永远认证失败"。
     *
     * @param sessionStore 会话存储
     * @param secretBase64 密钥的 Base64
     * @return 认证器；未配置密钥时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticator web4jAuthenticator(
            SessionStore<Web4jSession> sessionStore,
            @Value(SECRET_PROPERTY) String secretBase64) {

        if (StringUtils.isBlank(secretBase64)) {
            log.warn("[web4j-shiro]-装配-未配置 web4j.session.secret，会话认证不启用");
            return null;
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(secretBase64);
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
     * @param authenticator 会话认证器，可为 {@code null}
     * @return Realm；认证器不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jShiroRealm web4jShiroRealm(Web4jAuthenticator authenticator) {
        return Objects.isNull(authenticator) ? null : new Web4jShiroRealm(authenticator);
    }

    /**
     * 安全管理器。
     *
     * <p>只用 {@link DefaultWebSecurityManager} 而不是默认的 {@code DefaultSecurityManager}：
     * 后者不认 Servlet 的请求上下文，{@code ShiroFilterFactoryBean} 会报"不是在 Web 环境"。
     *
     * @param realm web4j 的 Realm，可为 {@code null}
     * @return 安全管理器；Realm 不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public DefaultWebSecurityManager securityManager(Web4jShiroRealm realm) {
        if (Objects.isNull(realm)) {
            log.warn("[web4j-shiro]-装配-Realm 未创建，SecurityManager 不注册");
            return null;
        }

        DefaultWebSecurityManager manager = new DefaultWebSecurityManager();
        manager.setRealm(realm);
        return manager;
    }

    /**
     * 用 web4j 凭证做 Shiro 认证的过滤器。
     *
     * <p>只注册成 Bean，<b>不自动挂到过滤器链上</b>——哪些路径要用它，是使用方在
     * {@code ShiroFilterFactoryBean.filterChainDefinitionMap} 里决定的：
     * <pre>{@code
     * bean.setFilters(Map.of("web4j", web4jShiroFilter));
     * bean.setFilterChainDefinitionMap(Map.of(
     *         "/api/public/**", "anon",
     *         "/api/**", "web4j"
     * ));
     * }</pre>
     *
     * <p>不像 Spring Security 那边需要 {@code addFilterBefore}：Shiro 的过滤器注册
     * 是靠名字而非类型，本来就在使用方的配置里。
     *
     * @param extractor 凭证提取器
     * @return 认证过滤器
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jShiroFilter web4jShiroFilter(Web4jCredentialExtractor extractor) {
        return new Web4jShiroFilter(extractor);
    }

    /**
     * 让 {@code @RequiresRoles} / {@code @RequiresPermissions} 生效的切面。
     *
     * <p>不加这个，注解会被静默忽略——方法照常执行，权限检查一点没做。
     * 这比报错更危险，因为使用者会以为注解已经生效。
     *
     * @param securityManager 安全管理器
     * @return 授权切面；安全管理器不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthorizationAttributeSourceAdvisor authorizationAttributeSourceAdvisor(
            SecurityManager securityManager) {
        if (Objects.isNull(securityManager))
            return null;

        AuthorizationAttributeSourceAdvisor advisor = new AuthorizationAttributeSourceAdvisor();
        advisor.setSecurityManager(securityManager);
        return advisor;
    }

    /**
     * 让上面的切面被自动应用到 Bean 上。
     *
     * <p>与 {@link #lifecycleBeanPostProcessor()} 一样必须是 {@code static}——
     * 它也是 {@code BeanPostProcessor}。
     *
     * @return 自动代理创建器
     */
    @Bean
    @ConditionalOnMissingBean
    public static DefaultAdvisorAutoProxyCreator defaultAdvisorAutoProxyCreator() {
        DefaultAdvisorAutoProxyCreator creator = new DefaultAdvisorAutoProxyCreator();
        creator.setProxyTargetClass(true);
        return creator;
    }
}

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
package com.asialjim.web4j.starter.mvc;

import com.asialjim.util4j.jackson.JacksonUtil;
import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.mvc.credential.Web4jAuthFilter;
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.session.SessionStore;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;

import java.util.Base64;

/**
 * MVC starter 装配。
 *
 * <p>三件事：
 * <ol>
 *   <li>把 {@code util4j} 的 Jackson 配置接进 Boot 的构建流程</li>
 *   <li>提供默认的凭证提取器</li>
 *   <li>在没有安全框架时，提供基础的会话认证过滤器</li>
 * </ol>
 *
 * <p><b>第三项按 classpath 自动判断</b>：引入了 Spring Security 或 Shiro 就不注册，
 * 它们有自己的过滤链，再叠一层会让同一个请求走两遍 {@code Web4jAuthenticator}。
 *
 * <p>用 classpath 而不是"容器里有没有对应 Bean"：自动配置的执行顺序决定了
 * 别人声明的 Bean 此刻可能还没注册，那样判断会漏。类在不在 classpath 是确定的。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(JsonMapperBuilderCustomizer.class)
public class Web4jMvcStarterAutoConfiguration {

    /**
     * Spring Security 的过滤链类型。
     *
     * <p>用字符串而不是 {@code Class} 字面量：本模块不依赖 Spring Security，
     * 写成字面量会强制引入依赖。
     */
    private static final String SPRING_SECURITY_CHAIN =
            "org.springframework.security.web.SecurityFilterChain";

    /**
     * Shiro 的过滤器工厂类型。
     */
    private static final String SHIRO_FILTER_FACTORY =
            "org.apache.shiro.spring.web.ShiroFilterFactoryBean";

    /**
     * 注册配置 Bean 并绑定 {@code web4j.*}。
     *
     * <p><b>注解标在方法上而不是 {@link Web4jProperties} 类上</b>：那个类在
     * {@code web4j-spring-mvc}，那个模块刻意不依赖 Spring Boot。放在这里还有一个
     * 好处——{@code @EnableConfigurationProperties(X.class)} 对没有注解的类只注册、
     * 不绑定（配置全读成默认值，不报错），而标在 {@code @Bean} 上不存在这个陷阱。
     *
     * @return 配置
     */
    @Bean
    @ConditionalOnMissingBean
    @ConfigurationProperties(prefix = "web4j")
    public Web4jProperties web4jProperties() {
        return new Web4jProperties();
    }

    /**
     * 把 {@code util4j} 的 Jackson 统一配置接进 Boot 的构建流程。
     *
     * <p>Jackson 3 的 {@code ObjectMapper} 不可变，构建完成后无法再改配置——所以
     * 只能在 builder 阶段介入。这也是 {@code JacksonUtil} 只提供 {@code MapperBuilder}
     * 入口的原因。
     *
     * <p><b>时区跟随 {@code ZoneId.systemDefault()}</b>，会盖掉
     * {@code spring.jackson.time-zone}。这是刻意的：既然经由 {@code JacksonUtil} 的
     * 序列化要口径一致，就不能出现"Boot 配了一个、工具类用了另一个"的撕裂。
     * 需要指定时区请设 JVM 的 {@code -Duser.timezone} 或容器的 {@code TZ}。
     *
     * @return 构建器定制器
     */
    @Bean
    @ConditionalOnMissingBean(name = "web4jJsonMapperBuilderCustomizer")
    public JsonMapperBuilderCustomizer web4jJsonMapperBuilderCustomizer() {
        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-Jackson 时区={}", JacksonUtil.DEFAULT_ZONE);

        return JacksonUtil::init;
    }

    /**
     * 默认凭证提取器。
     *
     * <p>按 {@code web4j.auth.source} 决定从 Cookie 还是请求头取。
     *
     * @param properties 配置
     * @return 提取器
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jCredentialExtractor web4jCredentialExtractor(
            Web4jProperties properties) {

        Web4jProperties.Session session = properties.getSession();
        Web4jProperties.Access access = properties.getAccess();

        return access.getSource() == Web4jProperties.Access.Source.COOKIE
                ? Web4jCredentialExtractor.cookies(session.getTokenKey(), session.getCsrfKey())
                : Web4jCredentialExtractor.header(session.getTokenKey(), session.getCsrfKey());
    }

    /**
     * 基础认证用的会话认证器。
     *
     * <p>只在没有安全框架时注册——{@code web4j-spring-security} / {@code web4j-spring-shiro}
     * 会自己声明同名 Bean，那个优先级更高。
     *
     * <p>缺 {@code SessionStore} 或密钥时不注册，避免"装配完成但永远认证失败"。
     *
     * @param sessionStore 会话存储，可为 {@code null}
     * @param properties   配置
     * @return 认证器；条件不满足时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnMissingClass({
            SPRING_SECURITY_CHAIN,
            SHIRO_FILTER_FACTORY
    })
    public Web4jAuthenticator web4jAuthenticator(
            ObjectProvider<SessionStore<Web4jSession>> sessionStore,
            Web4jProperties properties) {

        SessionStore<Web4jSession> store = sessionStore.getIfAvailable();
        if (store == null) {
            log.warn("[web4j-starter]-装配-容器里没有 SessionStore，基础认证不启用");
            return null;
        }

        Web4jProperties.Session sessionProperties = properties.getSession();

        if (sessionProperties.notConfigured()) {
            log.warn("[web4j-starter]-装配-未配置 web4j.session.secret，基础认证不启用");
            return null;
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(sessionProperties.getSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("web4j.session.secret 不是合法的 Base64，请检查配置", e);
        }

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-基础认证已启用");
        return new Web4jAuthenticator(store, secret);
    }

    /**
     * 基础认证过滤器。
     *
     * <p>没引安全框架时，它负责"尝试认证 + 路径判定 + 失败转交"。
     *
     * @param authenticatorProvider 会话认证器，可为空
     * @param extractor             凭证提取器
     * @param properties            配置
     * @return 认证过滤器；认证器不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnMissingClass({
            SPRING_SECURITY_CHAIN,
            SHIRO_FILTER_FACTORY
    })
    public Web4jAuthFilter web4jAuthFilter(
            ObjectProvider<Web4jAuthenticator> authenticatorProvider,
            Web4jCredentialExtractor extractor,
            Web4jProperties properties) {

        // 用 ObjectProvider 而不是直接注入：没有 SessionStore 时
        // web4jAuthenticator 返回 null，注册出来的是 NullBean，
        // 按类型注入会抛 NoSuchBeanDefinitionException，整个应用起不来——
        // 而这里期望的行为只是"不启用基础认证"
        Web4jAuthenticator authenticator = authenticatorProvider.getIfAvailable();
        if (authenticator == null)
            return null;

        Web4jProperties.Access access = properties.getAccess();

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-基础认证过滤器 放行={}，其余需登录", access.getPermitAll());

        return new Web4jAuthFilter(authenticator, extractor, access.getPermitAll());
    }
}

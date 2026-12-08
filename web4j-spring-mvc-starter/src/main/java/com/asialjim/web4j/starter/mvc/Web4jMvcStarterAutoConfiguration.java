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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
 * <p><b>引了 Spring Security 或 Shiro 就应该关掉第三项</b>
 * （{@code web4j.auth.enabled=false}）——它们有自己的过滤链，重复认证会让
 * 同一个请求走两遍 {@code Web4jAuthenticator}，多一次 SessionStore 读取。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(JsonMapperBuilderCustomizer.class)
@EnableConfigurationProperties({Web4jMvcStarterProperties.class, Web4jProperties.class})
public class Web4jMvcStarterAutoConfiguration {

    /**
     * 把 {@code util4j} 的 Jackson 统一配置接进 Boot 的构建流程。
     *
     * <p>Jackson 3 的 {@code ObjectMapper} 不可变，构建完成后无法再改配置——所以
     * 只能在 builder 阶段介入。这也是 {@code JacksonUtil} 只提供 {@code MapperBuilder}
     * 入口的原因。
     *
     * @param properties 配置
     * @return 构建器定制器
     */
    @Bean
    @ConditionalOnMissingBean(name = "web4jJsonMapperBuilderCustomizer")
    public JsonMapperBuilderCustomizer web4jJsonMapperBuilderCustomizer(Web4jMvcStarterProperties properties) {
        var zone = properties.getZone();

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-Jackson 时区={}", zone);

        return builder -> JacksonUtil.init(builder, zone);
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
    @ConditionalOnProperty(prefix = "web4j.access", name = "basic-enabled", havingValue = "true", matchIfMissing = true)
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
     * @param authenticator 会话认证器，可为 {@code null}
     * @param extractor     凭证提取器
     * @param properties    配置
     * @return 认证过滤器；认证器不存在时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "web4j.access", name = "basic-enabled", havingValue = "true", matchIfMissing = true)
    public Web4jAuthFilter web4jAuthFilter(
            Web4jAuthenticator authenticator,
            Web4jCredentialExtractor extractor,
            Web4jProperties properties) {

        if (authenticator == null)
            return null;

        Web4jProperties.Access access = properties.getAccess();

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-基础认证过滤器 permitAll={} authenticated={} 默认需登录={}",
                    access.getPermitAll(), access.getAuthenticated(), access.isDefaultAuthenticated());

        return new Web4jAuthFilter(authenticator, extractor,
                access.getPermitAll(), access.getAuthenticated(), access.isDefaultAuthenticated());
    }
}

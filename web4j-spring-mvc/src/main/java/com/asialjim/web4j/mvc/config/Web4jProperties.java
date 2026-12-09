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
package com.asialjim.web4j.mvc.config;

import lombok.Data;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * {@code web4j} 的全部配置。
 *
 * <h2>为什么在这里而不在 core</h2>
 *
 * <p>这些配置项——密钥、凭证键名、路径规则——描述的全是 <b>HTTP 交互</b>：请求头怎么读、
 * 哪些 URL 要拦。{@code web4j-core} 刻意不依赖 Servlet，把它放进去会让那个"纯逻辑"
 * 的边界破掉。
 *
 * <h2>为什么是纯 POJO</h2>
 *
 * <p>不带 {@code @ConfigurationProperties}：本模块<b>不依赖 Spring Boot</b>，
 * 连 {@code spring-boot} 那个只有注解的包都不引。
 *
 * <p>绑定由 starter 完成——注解标在 {@code @Bean} 方法上而不是类上：
 *
 * <pre>{@code
 * @Bean
 * @ConfigurationProperties(prefix = "web4j")
 * public Web4jProperties web4jProperties() {
 *     return new Web4jProperties();
 * }
 * }</pre>
 *
 * <p>这个位置是有讲究的：{@code @EnableConfigurationProperties(X.class)} 对没有注解的
 * 类只注册、不绑定——配置读进来全是默认值，不报错。标在 {@code @Bean} 上就没有
 * 这个陷阱，而且把"怎么绑定"这件事留在了知道 Spring Boot 存在的那一层。
 *
 * <p>类本身因此保持纯 POJO：默认构造 + setter，任何环境 {@code new} 出来就能用，
 * 测试里不需要起容器。
 *
 * <h2>为什么 access 只有一份</h2>
 *
 * <p>基础认证、Spring Security、Shiro 三条路径需要的是<b>同一组访问规则</b>：
 * 哪些放行、哪些要登录、没匹配默认怎么办。分开配会让使用方在两处写同样的内容，
 * 而它们本来就该保持一致——一个接口不该在基础认证下是公开的、在 Security 下是受保护的。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
public class Web4jProperties {

    /**
     * 内部调用识别。
     */
    private Internal internal = new Internal();

    /**
     * 会话凭证。
     */
    private Session session = new Session();

    /**
     * 访问规则。
     */
    private Access access = new Access();

    /**
     * 内部调用识别配置。
     */
    @Data
    public static class Internal {

        /**
         * 共享密钥的 Base64。
         *
         * <p>为空表示<b>关闭内部调用识别</b>，所有请求按外部处理——安全默认。
         */
        private String secret = "";

        /**
         * 内部调用凭证的有效期（秒）。
         */
        private long maxAgeSeconds = 30;

        /**
         * @return 是否<b>没有</b>配置密钥
         */
        public boolean notConfigured() {
            return this.secret == null || this.secret.isBlank();
        }
    }

    /**
     * 会话凭证配置。
     *
     * <p>三条认证路径共用——它们校验的是同一套凭证。
     */
    @Data
    public static class Session {

        /**
         * 凭证签名密钥的 Base64。
         *
         * <p>为空表示<b>不启用会话认证</b>。密钥至少 16 字节，不合法时启动失败而不是降级。
         */
        private String secret = "";

        /**
         * 访问令牌的键名。
         *
         * <p>既可以是 Cookie 名，也可以是请求头名——由 {@code access.source} 决定。
         */
        private String tokenKey = "x-web4j-token";

        /**
         * CSRF 令牌的键名。
         */
        private String csrfKey = "x-web4j-csrf";

        /**
         * @return 是否已配置密钥
         */
        public boolean notConfigured() {
            return this.secret == null || this.secret.isBlank();
        }
    }

    /**
     * 访问规则。
     *
     * <p><b>只有两类</b>：{@link #permitAll} 里的无需登录，<b>其余全部需要登录</b>。
     *
     * <p>不提供"哪些路径需要登录"这一项不是偷懒——它只会制造第三种状态：
     * 一个接口既不在放行名单、也不在需登录名单，于是它的可见性取决于
     * {@code default-*} 的默认值。两档之外没有第三种，这个问题就不存在。
     */
    @Data
    public static class Access {

        /**
         * 完全放行的路径（Ant 风格）。
         *
         * <p>对应 Shiro 的 {@code anon}。登录页、健康检查、静态资源、登录接口本身都该在这里。
         */
        private Set<String> permitAll = new LinkedHashSet<>(
                Set.of("/login", "/health", "/actuator/**"));

        /**
         * 凭证来源。
         *
         * <p>只影响基础认证（{@code Web4jAuthFilter}）——Spring Security 与 Shiro
         * 的提取器由各自 starter 决定。
         */
        private Source source = Source.HEADER;

        /**
         * 凭证来源。
         */
        public enum Source {

            /**
             * 从 Cookie 取。传统 Web，浏览器自动携带。
             */
            COOKIE,

            /**
             * 从请求头取。前后端分离、小程序，代码显式设置。
             */
            HEADER
        }
    }
}

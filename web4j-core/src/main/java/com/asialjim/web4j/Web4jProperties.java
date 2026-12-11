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
package com.asialjim.web4j;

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
     * 下游身份头。
     */
    private Identity identity = new Identity();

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
    /**
     * 网关 / 服务向下游传递的身份头。
     *
     * <h2>为什么这些头必须可配</h2>
     *
     * <p>下游服务读哪个头当"当前用户"不是本库能决定的——存量系统可能用
     * {@code x-user-id}，也可能用 {@code uid}。写死一个默认值，要么对不上存量系统，
     * 要么逼着人家改代码。
     *
     * <h2>默认值为什么和 LogCons 一致</h2>
     *
     * <p>{@code x-session-id} / {@code x-trace-id} 在 {@link com.asialjim.standard4j.log.LogCons}
     * 里已经定义，日志上下文（MDC）用的就是这两个键。身份头用同一组名字，
     * 一条请求的日志、下游收到的头、调用方看到的响应头才能对上号。
     *
     * <h2>这个配置同时决定"抹掉哪些头"</h2>
     *
     * <p>网关把请求转发给下游之前，必须先把客户端传来的这些头<b>全部删掉</b>，
     * 再写入自己算出的值。否则客户端可以直接伪造 {@code x-user-id} 冒充他人。
     *
     * <p>所以：<b>这里列出几个头，就有几个头受保护</b>。少配一个就是一个伪造入口。
     *
     * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
     */
    @Data
    public static class Identity {

        /**
         * 网关向下游传递<b>用户身份凭证</b>用的头名。
         *
         * <h2>凭证的值不变，只换位置</h2>
         *
         * <p>前端可能通过 Cookie 传凭证，也可能放在某个自定义头里。网关验证完之后，
         * 把<b>同一个凭证值</b>放到这个头里转发给下游——<b>不重新签发</b>。
         *
         * <p>所以这个配置表达的是"下游从哪个头读凭证"，不是"网关签什么"。
         * 下游读 {@code Authorization}，这里就配 {@code Authorization}；
         * 下游读 {@code x-user-token}，这里就配 {@code x-user-token}。
         *
         * <h2>为什么不复用 {@code session.tokenKey}</h2>
         *
         * <p>{@code session.tokenKey} 是<b>前端与网关</b>之间的约定，
         * 这一项是<b>网关与下游</b>之间的约定。两者可以不同——常见做法就是前端用 Cookie、
         * 下游用 {@code Authorization}。合并成一项会逼着两边用同一个名字。
         */
        private String tokenKey = "x-user-token";

        /**
         * 网关向下游传递 <b>CSRF 凭证</b>用的头名。
         *
         * <p>与 {@link #tokenKey} 同理：值不变，只换位置。
         */
        private String csrfKey = "x-user-csrf";

        /**
         * 用户编号。
         */
        private String userId = "x-user-id";

        /**
         * 会话编号 —— 与日志上下文的 {@code x-session-id} 同名。
         */
        private String sessionId = com.asialjim.standard4j.log.LogCons.xSessionId;

        /**
         * 链路编号 —— 与日志上下文的 {@code x-trace-id} 同名。
         */
        private String traceId = com.asialjim.standard4j.log.LogCons.xTraceId;

        /**
         * 身份签名的时间戳。
         */
        private String timestamp = "x-timestamp";

        /**
         * 身份签名的随机串。
         */
        private String nonce = "x-nonce";

        /**
         * 身份签名。
         */
        private String sign = "x-sign";

        /**
         * 全部身份头名 —— 用于"先删再写"。
         *
         * <p>返回 {@link java.util.LinkedHashSet}：顺序稳定，日志里看到的就是配置顺序。
         *
         * <p>空值会被跳过——使用方可以把不用的头设成空字符串关掉。
         *
         * @return 头名集合，永不为 {@code null}
         */
        public java.util.Set<String> all() {
            java.util.Set<String> headers = new java.util.LinkedHashSet<>(8);

            addIfPresent(headers, this.tokenKey);
            addIfPresent(headers, this.csrfKey);
            addIfPresent(headers, this.userId);
            addIfPresent(headers, this.sessionId);
            addIfPresent(headers, this.traceId);
            addIfPresent(headers, this.timestamp);
            addIfPresent(headers, this.nonce);
            addIfPresent(headers, this.sign);

            return headers;
        }

        private static void addIfPresent(java.util.Set<String> target, String header) {
            if (header != null && !header.isBlank())
                target.add(header);
        }
    }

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

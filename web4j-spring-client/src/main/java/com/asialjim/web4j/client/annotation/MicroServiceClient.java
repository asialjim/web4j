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
package com.asialjim.web4j.client.annotation;

import org.springframework.core.annotation.AliasFor;

import java.lang.annotation.*;

/**
 * 标记一个 {@code @HttpExchange} 接口是<b>微服务客户端</b>。
 *
 * <h2>与普通客户端的区别</h2>
 *
 * <table border="1">
 *   <caption>两种客户端</caption>
 *   <tr><th></th><th>微服务客户端</th><th>普通客户端</th></tr>
 *   <tr><td>标记</td><td>本注解 + {@code @HttpExchange}</td><td>只有 {@code @HttpExchange}</td></tr>
 *   <tr><td>地址来源</td><td>本注解的 {@link #value()}，即服务名</td>
 *       <td>{@code @HttpExchange} 里的 URL</td></tr>
 *   <tr><td>构建用的 Builder</td><td>{@code @LoadBalanced RestClient.Builder}</td>
 *       <td>普通 {@code RestClient.Builder}</td></tr>
 *   <tr><td>内部调用签名</td><td>有</td><td>无</td></tr>
 *   <tr><td>响应头还原</td><td>有</td><td>无</td></tr>
 * </table>
 *
 * <h2>为什么服务名放这里而不是 {@code @HttpExchange}</h2>
 *
 * <p>{@code @HttpExchange(url = "order-service")} 看起来像个地址，但它不是——它需要
 * 经过负载均衡才能变成真实 URL。把服务名单独放在本注解上，两者的区别在声明处就一目了然：
 * {@code @HttpExchange} 只描述"调它的哪个接口"，本注解描述"调哪个服务"。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * @MicroServiceClient("order-service")
 * @HttpExchange("/api/order")
 * public interface OrderClient {
 *
 *     @GetExchange("/{id}")
 *     Result<Order> findById(@PathVariable("id") Long id);
 * }
 * }</pre>
 *
 * <p><b>需要 classpath 上有 Spring Cloud LoadBalancer</b>。本注解只负责挑对
 * {@code @LoadBalanced} 那个 Builder；服务名怎么变成地址由它接管，web4j 不参与。
 * 没引 LoadBalancer 时启动失败——服务名不是地址，静默失败只会变成运行期的
 * "连不上 order-service" 这种莫名其妙的错误。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 * @see EnableWeb4jClients
 */
@Documented
@Inherited
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface MicroServiceClient {

    /**
     * 注册中心里的服务名。
     *
     * <p>会拼成 {@code http://<service>} 作为 {@code RestClient} 的 baseUrl，
     * 由 Spring Cloud LoadBalancer 解析成真实实例地址。
     *
     * @return 服务名
     */
    @AliasFor("value")
    String service() default "";

    /**
     * {@link #service()} 的别名。
     *
     * @return 服务名
     */
    @AliasFor("service")
    String value() default "";
}

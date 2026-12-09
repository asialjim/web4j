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

import com.asialjim.web4j.client.registrar.Web4jClientRegistrar;
import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/**
 * 开启 {@code @HttpExchange} 客户端的扫描与注册。
 *
 * <p>扫描目标是 {@link org.springframework.web.service.annotation.HttpExchange @HttpExchange}
 * 标注的接口，其中带 {@link MicroServiceClient} 的走负载均衡 + 内部调用协议，
 * 其余按普通客户端处理。
 *
 * <pre>{@code
 * @Configuration
 * @EnableWeb4jClients(basePackages = "com.example.api.client")
 * public class ClientConfig {}
 * }</pre>
 *
 * <p>不指定 {@code basePackages} 时扫描本注解所在类所属的包。
 *
 * <p>刻意做成显式注解而不是自动配置扫描：客户端的包范围只有使用方知道，
 * 让框架去猜要么扫太宽（把别人的客户端也注册了），要么扫太窄（漏掉）。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Documented
@Inherited
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(Web4jClientRegistrar.class)
public @interface EnableWeb4jClients {

    /**
     * 要扫描的包。
     *
     * @return 包名；为空时用本注解所在类的包
     */
    String[] basePackages() default {};
}
